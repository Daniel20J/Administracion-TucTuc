package com.tuctuc.tuctucs;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.api.PageResponse;
import com.tuctuc.common.audit.AuditWriter;
import com.tuctuc.common.ids.UuidGenerator;
import com.tuctuc.common.idempotency.IdempotencyService;
import com.tuctuc.common.security.Role;
import com.tuctuc.lineas.FleetAccess;
import com.tuctuc.lineas.FleetService;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VehicleService {
    private final VehicleRepository repo;
    private final FleetAccess access;
    private final FleetService fleet;
    private final UuidGenerator ids;
    private final AuditWriter audit;
    private final IdempotencyService idempotency;
    private final Clock clock;
    public VehicleService(VehicleRepository repo,FleetAccess access,FleetService fleet,UuidGenerator ids,AuditWriter audit,IdempotencyService idempotency,Clock clock){this.repo=repo;this.access=access;this.fleet=fleet;this.ids=ids;this.audit=audit;this.idempotency=idempotency;this.clock=clock;}
    @Transactional(readOnly=true)
    public PageResponse<VehicleDtos.Vehicle> list(int page,int size,String q,Boolean activo,UUID propietarioId,String sort){
        FleetAccess.page(page,size);var args=new ArrayList<Object>();String where=" WHERE "+access.vehicleScope(access.actor(),args,"v");
        if(q!=null&&!q.isBlank()){where+=" AND (strpos(lower(v.placa),lower(?))>0 OR strpos(lower(v.marca),lower(?))>0 OR strpos(lower(v.modelo),lower(?))>0)";args.add(q.trim());args.add(q.trim());args.add(q.trim());}
        if(activo!=null){where+=" AND v.activo=?";args.add(activo);}
        if(propietarioId!=null){where+=" AND v.propietario_id=?";args.add(propietarioId);}
        long count=repo.jdbc().queryForObject("SELECT count(*) FROM tuctuc.tuc_tuc v "+where,Long.class,args.toArray());String order=order(sort);args.add(size);args.add((long)page*size);
        return PageResponse.of(repo.find(where+" ORDER BY "+order+" LIMIT ? OFFSET ?",args.toArray()),page,size,count);
    }
    public VehicleDtos.Vehicle get(UUID id){var args=new ArrayList<Object>();String where=access.vehicleScope(access.actor(),args,"v");args.add(id);return repo.find("WHERE "+where+" AND v.id=?",args.toArray()).stream().findFirst().orElseThrow(FleetAccess::missing);}
    @Transactional
    public VehicleDtos.Vehicle create(UUID operation,VehicleDtos.Create request){
        var actor=access.admin();UUID id=idempotency.execute(actor.userId(),operation,"POST:/tuc-tucs",request,()->{
            fleet.lockFleet();fleet.ownerUser(request.propietarioId());UUID result=ids.newId();
            repo.jdbc().update("INSERT INTO tuctuc.tuc_tuc(id,placa,marca,modelo,anio,color,propietario_id) VALUES (?,?,?,?,?,?,?)",result,FleetAccess.upper(request.placa()),request.marca().trim(),request.modelo().trim(),request.anio(),request.color().trim(),request.propietarioId());
            repo.jdbc().update("INSERT INTO tuctuc.tuc_tuc_activacion_historial(id,tuc_tuc_id,activo,desde,motivo,registrado_por) VALUES (?,?,true,?,'ALTA',?)",ids.newId(),result,Timestamp.from(clock.instant().truncatedTo(ChronoUnit.MICROS)),actor.userId());
            audit.record(actor.userId(),"tuc_tuc",result,"VEHICLE_CREATED",0L);return result;});return get(id);
    }
    @Transactional
    public VehicleDtos.Vehicle update(UUID id,UUID operation,VehicleDtos.Update request){
        var actor=access.admin();get(id);UUID result=idempotency.execute(actor.userId(),operation,"PUT:/tuc-tucs/"+id,request,()->{
            fleet.lockFleet();
            int changed=repo.jdbc().update("UPDATE tuctuc.tuc_tuc SET placa=?,marca=?,modelo=?,anio=?,color=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=? AND version=?",FleetAccess.upper(request.placa()),request.marca().trim(),request.modelo().trim(),request.anio(),request.color().trim(),id,request.version());
            if(changed!=1)throw FleetAccess.conflict();audit.record(actor.userId(),"tuc_tuc",id,"VEHICLE_UPDATED",request.version()+1);return id;});return get(result);
    }
    @Transactional
    public VehicleDtos.Vehicle activation(UUID id,UUID operation,VehicleDtos.Activation request){
        var actor=access.actor();if(actor.role()==Role.PILOTO)throw new ApiException(HttpStatus.FORBIDDEN,"ACCESS_DENIED","Acceso denegado");get(id);
        UUID result=idempotency.execute(actor.userId(),operation,"PATCH:/tuc-tucs/"+id+"/activo",request,()->{
            fleet.lockFleet();var current=repo.jdbc().queryForMap("SELECT * FROM tuctuc.tuc_tuc WHERE id=? FOR UPDATE",id);
            if(((Number)current.get("version")).longValue()!=request.version())throw FleetAccess.conflict();
            if(current.get("activo").equals(request.activo()))return id;
            var history=repo.jdbc().queryForList("SELECT * FROM tuctuc.tuc_tuc_activacion_historial WHERE tuc_tuc_id=? AND hasta IS NULL FOR UPDATE",id);
            Instant now=clock.instant().truncatedTo(ChronoUnit.MICROS);
            if(!history.isEmpty()){
                Object value=history.getFirst().get("desde");Instant start=value instanceof Timestamp t?t.toInstant():((OffsetDateTime)value).toInstant();if(!now.isAfter(start))now=start.plus(1,ChronoUnit.MICROS);
                repo.jdbc().update("UPDATE tuctuc.tuc_tuc_activacion_historial SET hasta=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=?",Timestamp.from(now),history.getFirst().get("id"));
            }
            repo.jdbc().update("UPDATE tuctuc.tuc_tuc SET activo=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=?",request.activo(),id);
            repo.jdbc().update("INSERT INTO tuctuc.tuc_tuc_activacion_historial(id,tuc_tuc_id,activo,desde,motivo,registrado_por) VALUES (?,?,?,?,?,?)",ids.newId(),id,request.activo(),Timestamp.from(now),request.motivo().trim(),actor.userId());
            fleet.vehicleStateChanged(id,request.motivo(),actor.userId());audit.record(actor.userId(),"tuc_tuc",id,request.activo()?"VEHICLE_ENABLED":"VEHICLE_DISABLED",request.version()+1);return id;});return get(result);
    }
    private String order(String sort){String value=sort==null?"placa,asc":sort;String[] parts=value.split(",",-1);if(parts.length!=2||!List.of("placa","marca","modelo","anio","id").contains(parts[0])||!List.of("asc","desc").contains(parts[1]))throw new ApiException(HttpStatus.BAD_REQUEST,"VALIDATION_ERROR","Ordenamiento no permitido");return "v."+parts[0]+" "+parts[1]+",v.id";}
}
