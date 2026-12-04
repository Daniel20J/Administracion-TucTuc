package com.tuctuc.lineas;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.api.PageResponse;
import com.tuctuc.common.audit.AuditWriter;
import com.tuctuc.common.ids.UuidGenerator;
import com.tuctuc.common.idempotency.IdempotencyService;
import com.tuctuc.common.security.Role;
import com.tuctuc.common.security.UserDirectory;
import com.tuctuc.personas.PersonDtos;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class FleetService {
    private final FleetRepository repo;
    private final FleetAccess access;
    private final UserDirectory users;
    private final UuidGenerator ids;
    private final AuditWriter audit;
    private final IdempotencyService idempotency;
    private final Clock clock;
    private final ObjectMapper json;
    public FleetService(FleetRepository repo,FleetAccess access,UserDirectory users,UuidGenerator ids,AuditWriter audit,IdempotencyService idempotency,Clock clock,ObjectMapper json){
        this.repo=repo;this.access=access;this.users=users;this.ids=ids;this.audit=audit;this.idempotency=idempotency;this.clock=clock;this.json=json;
    }
    @Transactional(readOnly=true)
    public PageResponse<LineDtos.Line> list(int page,int size,String q,String estado,UUID propietarioId,String sort){
        FleetAccess.page(page,size);var actor=access.actor();var args=new ArrayList<Object>();String where=" WHERE "+access.lineScope(actor,args,"l");
        if(q!=null&&!q.isBlank()){where+=" AND strpos(lower(l.numero),lower(?))>0";args.add(q.trim());}
        if(propietarioId!=null){where+=" AND l.propietario_id=?";args.add(propietarioId);}
        if(estado!=null&&!estado.isBlank()){
            if(!List.of("OPERANDO","INACTIVO","SIN_PILOTO","SIN_VEHICULO","VARADO","SIN_PERMISO").contains(estado))throw bad("Estado no permitido");
            where+=" AND ("+FleetRepository.STATE+")=?";args.add(estado);
        }
        long count=repo.jdbc().queryForObject("SELECT count(*) "+FleetRepository.JOINS+where,Long.class,args.toArray());
        String order=order(sort);args.add(size);args.add((long)page*size);
        return PageResponse.of(repo.lines(where+" ORDER BY "+order+" LIMIT ? OFFSET ?",args.toArray()),page,size,count);
    }
    public LineDtos.Line get(UUID id){var args=new ArrayList<Object>();String where=access.lineScope(access.actor(),args,"l");args.add(id);return repo.lines(" WHERE "+where+" AND l.id=?",args.toArray()).stream().findFirst().orElseThrow(FleetAccess::missing);}
    public LineDtos.History history(UUID id){var actor=access.actor();if(actor.role()==Role.PILOTO)throw forbidden();get(id);return repo.history(id);}
    @Transactional
    public LineDtos.Line create(UUID operation,LineDtos.Create request){
        var actor=access.admin();UUID id=idempotency.execute(actor.userId(),operation,"POST:/lineas",request,()->{
            lockFleet();ownerUser(request.propietarioId());UUID result=ids.newId();
            repo.jdbc().update("INSERT INTO tuctuc.linea(id,numero,propietario_id,observacion) VALUES (?,?,?,?)",result,FleetAccess.upper(request.numero()),request.propietarioId(),FleetAccess.text(request.observacion()));
            refreshState(result,"ALTA",actor.userId());audit.record(actor.userId(),"linea",result,"LINE_CREATED",0L);return result;});return get(id);
    }
    @Transactional
    public LineDtos.Line update(UUID id,UUID operation,LineDtos.Update request){
        var actor=access.admin();get(id);UUID result=idempotency.execute(actor.userId(),operation,"PUT:/lineas/"+id,request,()->{
            lockFleet();lockLine(id,request.version());
            repo.jdbc().update("UPDATE tuctuc.linea SET numero=?,observacion=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=?",FleetAccess.upper(request.numero()),FleetAccess.text(request.observacion()),id);
            audit.record(actor.userId(),"linea",id,"LINE_UPDATED",request.version()+1);return id;});return get(result);
    }
    @Transactional
    public LineDtos.Line assignVehicle(UUID id,UUID operation,LineDtos.VehicleAssignment request){
        var actor=access.admin();get(id);UUID result=idempotency.execute(actor.userId(),operation,"POST:/lineas/"+id+"/asignar-tuc-tuc",request,()->{
            lockFleet();var line=lockLine(id,request.version());var vehicle=locked("tuc_tuc",request.tucTucId());
            if(!line.get("propietario_id").equals(vehicle.get("propietario_id")))throw semantic("El vehículo y la línea deben pertenecer al mismo propietario");
            var other=repo.jdbc().queryForList("SELECT linea_id FROM tuctuc.linea_tuc_tuc WHERE tuc_tuc_id=? AND hasta IS NULL",request.tucTucId());
            if(!other.isEmpty())throw semantic("El vehículo ya tiene una línea vigente");
            var previous=current("linea_tuc_tuc","linea_id",id);
            Instant now=nextInstant(previous);
            if(previous!=null){close("linea_tuc_tuc",(UUID)previous.get("id"),now);bump("tuc_tuc",(UUID)previous.get("tuc_tuc_id"));}
            UUID assignment=ids.newId();
            repo.jdbc().update("INSERT INTO tuctuc.linea_tuc_tuc(id,linea_id,tuc_tuc_id,desde,motivo,registrado_por) VALUES (?,?,?,?,?,?)",assignment,id,request.tucTucId(),Timestamp.from(now),request.motivo().trim(),actor.userId());
            int year=now.atZone(ZoneId.of("America/Guatemala")).getYear();
            for(String municipality:List.of("SAN_BENITO","FLORES"))repo.jdbc().update("INSERT INTO tuctuc.tarjeta_operaciones(id,linea_tuc_tuc_id,municipio,anio,fecha_vencimiento,registrado_por) VALUES (?,?,?,?,?,?)",ids.newId(),assignment,municipality,year,LocalDate.of(year,12,31),actor.userId());
            bump("linea",id);bump("tuc_tuc",request.tucTucId());refreshState(id,request.motivo(),actor.userId());
            audit.record(actor.userId(),"linea",id,"VEHICLE_ASSIGNED",request.version()+1);return id;});return get(result);
    }
    @Transactional
    public LineDtos.Line unassignVehicle(UUID id,UUID operation,LineDtos.Unassignment request){
        var actor=access.admin();get(id);UUID result=idempotency.execute(actor.userId(),operation,"POST:/lineas/"+id+"/desasignar-tuc-tuc",request,()->{
            lockFleet();lockLine(id,request.version());var previous=current("linea_tuc_tuc","linea_id",id);if(previous==null)throw semantic("La línea no tiene vehículo asignado");
            close("linea_tuc_tuc",(UUID)previous.get("id"),nextInstant(previous));bump("tuc_tuc",(UUID)previous.get("tuc_tuc_id"));bump("linea",id);
            refreshState(id,request.motivo(),actor.userId());audit.record(actor.userId(),"linea",id,"VEHICLE_UNASSIGNED",request.version()+1);return id;});return get(result);
    }
    @Transactional
    public UUID assignPilot(UUID pilotId,UUID operation,LineDtos.PilotAssignment request){
        var actor=access.admin();var pilotBefore=pilotRow(pilotId);
        return idempotency.execute(actor.userId(),operation,"POST:/pilotos/"+pilotId+"/asignar",request,()->{
            lockFleet();users.requireActive((UUID)pilotBefore.get("usuario_id"),Role.PILOTO);var pilot=locked("piloto",pilotId);checkVersion(pilot,request.version());locked("linea",request.lineaId());
            if(!repo.jdbc().queryForList("SELECT id FROM tuctuc.asignacion_piloto WHERE linea_id=? AND hasta IS NULL",request.lineaId()).isEmpty())throw semantic("La línea ya tiene un piloto vigente");
            var previous=current("asignacion_piloto","piloto_id",pilotId);Instant now=nextInstant(previous);
            if(previous!=null){UUID oldLine=(UUID)previous.get("linea_id");close("asignacion_piloto",(UUID)previous.get("id"),now);bump("linea",oldLine);refreshState(oldLine,request.motivo(),actor.userId());}
            repo.jdbc().update("INSERT INTO tuctuc.asignacion_piloto(id,piloto_id,linea_id,desde,motivo,registrado_por) VALUES (?,?,?,?,?,?)",ids.newId(),pilotId,request.lineaId(),Timestamp.from(now),request.motivo().trim(),actor.userId());
            bump("piloto",pilotId);bump("linea",request.lineaId());refreshState(request.lineaId(),request.motivo(),actor.userId());audit.record(actor.userId(),"piloto",pilotId,"PILOT_ASSIGNED",request.version()+1);return pilotId;});
    }
    @Transactional
    public UUID unassignPilot(UUID pilotId,UUID operation,LineDtos.Unassignment request){
        var actor=access.admin();var before=pilotRow(pilotId);
        return idempotency.execute(actor.userId(),operation,"POST:/pilotos/"+pilotId+"/desasignar",request,()->{
            // User revocation and closing the assignment share this transaction; failures roll both back.
            lockFleet();users.deactivate((UUID)before.get("usuario_id"));var pilot=locked("piloto",pilotId);checkVersion(pilot,request.version());
            var previous=current("asignacion_piloto","piloto_id",pilotId);if(previous==null)throw semantic("El piloto no tiene asignación vigente");
            UUID line=(UUID)previous.get("linea_id");close("asignacion_piloto",(UUID)previous.get("id"),nextInstant(previous));bump("piloto",pilotId);bump("linea",line);refreshState(line,request.motivo(),actor.userId());audit.record(actor.userId(),"piloto",pilotId,"PILOT_UNASSIGNED",request.version()+1);return pilotId;});
    }
    @Transactional
    public LineDtos.Line state(UUID id,UUID operation,LineDtos.ManualState request){
        var actor=access.admin();get(id);UUID result=idempotency.execute(actor.userId(),operation,"PATCH:/lineas/"+id+"/estado",request,()->{
            lockFleet();lockLine(id,request.version());repo.jdbc().update("UPDATE tuctuc.linea SET causa_manual=?,version=version+1,updated_at=CURRENT_TIMESTAMP WHERE id=?",request.causaManual(),id);
            refreshState(id,request.motivo(),actor.userId());audit.record(actor.userId(),"linea",id,"LINE_CAUSE_CHANGED",request.version()+1);return id;});return get(result);
    }
    /** Called from the vehicle service in its existing transaction after an activation change. */
    @Transactional(propagation=Propagation.MANDATORY)
    public void vehicleStateChanged(UUID vehicleId,String reason,UUID actorId){
        for(UUID line:repo.jdbc().query("SELECT linea_id FROM tuctuc.linea_tuc_tuc WHERE tuc_tuc_id=? AND hasta IS NULL",(r,n)->r.getObject(1,UUID.class),vehicleId)){
            bump("linea",line);refreshState(line,reason,actorId);
        }
    }
    @Transactional(propagation=Propagation.MANDATORY)
    // All fleet transitions acquire this lock before user, parent or history row locks.
    public void lockFleet(){repo.jdbc().execute("SELECT pg_advisory_xact_lock(74012001)");}
    @Transactional(propagation=Propagation.MANDATORY)
    public void ownerUser(UUID ownerId){
        var rows=repo.jdbc().query("SELECT usuario_id FROM tuctuc.propietario WHERE id=?",(r,n)->r.getObject(1,UUID.class),ownerId);
        if(rows.isEmpty())throw FleetAccess.missing();users.requireActive(rows.getFirst(),Role.PROPIETARIO);
    }
    private Map<String,Object> pilotRow(UUID id){var rows=repo.jdbc().queryForList("SELECT id,usuario_id FROM tuctuc.piloto WHERE id=?",id);if(rows.isEmpty())throw FleetAccess.missing();return rows.getFirst();}
    private Map<String,Object> locked(String table,UUID id){var rows=repo.jdbc().queryForList("SELECT * FROM tuctuc."+table+" WHERE id=? FOR UPDATE",id);if(rows.isEmpty())throw FleetAccess.missing();return rows.getFirst();}
    private Map<String,Object> lockLine(UUID id,long version){var row=locked("linea",id);checkVersion(row,version);return row;}
    private void checkVersion(Map<String,Object> row,long version){if(((Number)row.get("version")).longValue()!=version)throw FleetAccess.conflict();}
    private void bump(String table,UUID id){repo.jdbc().update("UPDATE tuctuc."+table+" SET version=version+1,updated_at=CURRENT_TIMESTAMP WHERE id=?",id);}
    private Map<String,Object> current(String table,String column,UUID id){var rows=repo.jdbc().queryForList("SELECT * FROM tuctuc."+table+" WHERE "+column+"=? AND hasta IS NULL FOR UPDATE",id);return rows.isEmpty()?null:rows.getFirst();}
    private void close(String table,UUID id,Instant now){repo.jdbc().update("UPDATE tuctuc."+table+" SET hasta=?,version=version+1,updated_at=CURRENT_TIMESTAMP WHERE id=?",Timestamp.from(now),id);}
    private Instant nextInstant(Map<String,Object> previous){
        Instant now=clock.instant().truncatedTo(ChronoUnit.MICROS);
        if(previous!=null){Object value=previous.get("desde");Instant start=value instanceof Timestamp timestamp?timestamp.toInstant():((java.time.OffsetDateTime)value).toInstant();if(!now.isAfter(start))now=start.plus(1,ChronoUnit.MICROS);}
        return now;
    }
    private void refreshState(UUID id,String reason,UUID actorId){
        var line=repo.lines(" WHERE l.id=?",id).getFirst();var previous=current("linea_estado_historial","linea_id",id);Instant now=nextInstant(previous);
        if(previous!=null)close("linea_estado_historial",(UUID)previous.get("id"),now);
        repo.jdbc().update("INSERT INTO tuctuc.linea_estado_historial(id,linea_id,estado,desde,motivo,causas_snapshot,registrado_por) VALUES (?,?,?,?,?,CAST(? AS jsonb),?)",ids.newId(),id,line.estadoOperativo(),Timestamp.from(now),reason.trim(),json.writeValueAsString(line.causasEstado()),actorId);
    }
    private String order(String sort){String value=sort==null?"numero,asc":sort;String[] parts=value.split(",",-1);if(parts.length!=2||!List.of("numero","id","estadoOperativo").contains(parts[0])||!List.of("asc","desc").contains(parts[1]))throw bad("Ordenamiento no permitido");return (parts[0].equals("estadoOperativo")?"("+FleetRepository.STATE+")":"l."+parts[0])+" "+parts[1]+",l.id";}
    private ApiException semantic(String message){return new ApiException(HttpStatus.CONFLICT,"ASSIGNMENT_CONFLICT",message);}
    private ApiException bad(String message){return new ApiException(HttpStatus.BAD_REQUEST,"VALIDATION_ERROR",message);}
    private ApiException forbidden(){return new ApiException(HttpStatus.FORBIDDEN,"ACCESS_DENIED","Acceso denegado");}
}
