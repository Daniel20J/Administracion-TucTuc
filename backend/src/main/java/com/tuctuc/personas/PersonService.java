package com.tuctuc.personas;

import com.tuctuc.common.api.PageResponse;
import com.tuctuc.common.audit.AuditWriter;
import com.tuctuc.common.ids.UuidGenerator;
import com.tuctuc.common.idempotency.IdempotencyService;
import com.tuctuc.common.security.AccessActor;
import com.tuctuc.common.security.Role;
import com.tuctuc.lineas.FleetAccess;
import com.tuctuc.common.security.UserDirectory;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PersonService {
    private final PersonRepository repo;
    private final FleetAccess access;
    private final UserDirectory users;
    private final UuidGenerator ids;
    private final AuditWriter audit;
    private final IdempotencyService idempotency;
    public PersonService(PersonRepository repo,FleetAccess access,UserDirectory users,UuidGenerator ids,AuditWriter audit,IdempotencyService idempotency) {
        this.repo=repo;this.access=access;this.users=users;this.ids=ids;this.audit=audit;this.idempotency=idempotency;
    }
    @Transactional(readOnly=true)
    public PageResponse<PersonDtos.Owner> owners(int page,int size,String q,String sort) {
        FleetAccess.page(page,size);
        var actor=access.actor();var args=new ArrayList<Object>();var where=ownerScope(actor,args);
        if(q!=null&&!q.isBlank()){where+=" AND strpos(lower(o.nombre),lower(?))>0";args.add(q.trim());}
        long count=repo.jdbc().queryForObject("SELECT count(*) FROM tuctuc.propietario o WHERE "+where,Long.class,args.toArray());
        String order=order(sort,"o");args.add(size);args.add((long)page*size);
        return PageResponse.of(repo.owners("WHERE "+where+" ORDER BY "+order+" LIMIT ? OFFSET ?",args.toArray()),page,size,count);
    }
    public PersonDtos.Owner owner(UUID id){var args=new ArrayList<Object>();String where=ownerScope(access.actor(),args);args.add(id);return repo.owners("WHERE "+where+" AND o.id=?",args.toArray()).stream().findFirst().orElseThrow(FleetAccess::missing);}
    @Transactional(readOnly=true)
    public PageResponse<PersonDtos.Pilot> pilots(int page,int size,String q,String sort) {
        FleetAccess.page(page,size);var args=new ArrayList<Object>();String where=pilotScope(access.actor(),args);
        if(q!=null&&!q.isBlank()){where+=" AND (strpos(lower(p.nombre),lower(?))>0 OR strpos(lower(p.licencia),lower(?))>0)";args.add(q.trim());args.add(q.trim());}
        long count=repo.jdbc().queryForObject("SELECT count(*) FROM tuctuc.piloto p WHERE "+where,Long.class,args.toArray());
        String order=order(sort,"p");args.add(size);args.add((long)page*size);
        return PageResponse.of(repo.pilots("WHERE "+where+" ORDER BY "+order+" LIMIT ? OFFSET ?",args.toArray()),page,size,count);
    }
    public PersonDtos.Pilot pilot(UUID id){var args=new ArrayList<Object>();String where=pilotScope(access.actor(),args);args.add(id);return repo.pilots("WHERE "+where+" AND p.id=?",args.toArray()).stream().findFirst().orElseThrow(FleetAccess::missing);}
    @Transactional
    public PersonDtos.Owner createOwner(UUID operation,PersonDtos.CreateOwner request) {
        var actor=access.admin();UUID id=idempotency.execute(actor.userId(),operation,"POST:/propietarios",request,()->{
            users.requireActive(request.usuarioId(),Role.PROPIETARIO);var created=ids.newId();
            repo.jdbc().update("INSERT INTO tuctuc.propietario(id,usuario_id,nombre,telefono) VALUES (?,?,?,?)",created,request.usuarioId(),request.nombre().trim(),FleetAccess.text(request.telefono()));
            audit.record(actor.userId(),"propietario",created,"OWNER_CREATED",0L);return created;});return owner(id);
    }
    @Transactional
    public PersonDtos.Owner updateOwner(UUID id,UUID operation,PersonDtos.UpdateOwner request) {
        var actor=access.admin();owner(id);UUID result=idempotency.execute(actor.userId(),operation,"PUT:/propietarios/"+id,request,()->{
            int changed=repo.jdbc().update("UPDATE tuctuc.propietario SET nombre=?,telefono=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=? AND version=?",request.nombre().trim(),FleetAccess.text(request.telefono()),id,request.version());
            if(changed!=1)throw FleetAccess.conflict();audit.record(actor.userId(),"propietario",id,"OWNER_UPDATED",request.version()+1);return id;});return owner(result);
    }
    @Transactional
    public PersonDtos.Pilot createPilot(UUID operation,PersonDtos.CreatePilot request) {
        var actor=access.admin();UUID id=idempotency.execute(actor.userId(),operation,"POST:/pilotos",request,()->{
            users.requireActive(request.usuarioId(),Role.PILOTO);var created=ids.newId();
            repo.jdbc().update("INSERT INTO tuctuc.piloto(id,usuario_id,nombre,telefono,licencia,fecha_ingreso) VALUES (?,?,?,?,?,?)",created,request.usuarioId(),request.nombre().trim(),FleetAccess.text(request.telefono()),request.licencia().trim(),request.fechaIngreso());
            audit.record(actor.userId(),"piloto",created,"PILOT_CREATED",0L);return created;});return pilot(id);
    }
    @Transactional
    public PersonDtos.Pilot updatePilot(UUID id,UUID operation,PersonDtos.UpdatePilot request) {
        var actor=access.admin();pilot(id);UUID result=idempotency.execute(actor.userId(),operation,"PUT:/pilotos/"+id,request,()->{
            int changed=repo.jdbc().update("UPDATE tuctuc.piloto SET nombre=?,telefono=?,licencia=?,fecha_ingreso=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=? AND version=?",request.nombre().trim(),FleetAccess.text(request.telefono()),request.licencia().trim(),request.fechaIngreso(),id,request.version());
            if(changed!=1)throw FleetAccess.conflict();audit.record(actor.userId(),"piloto",id,"PILOT_UPDATED",request.version()+1);return id;});return pilot(result);
    }
    private String ownerScope(AccessActor actor,List<Object> args){
        if(actor.role()==Role.ADMIN)return "TRUE";
        if(actor.role()!=Role.PROPIETARIO)throw new com.tuctuc.common.api.ApiException(org.springframework.http.HttpStatus.FORBIDDEN,"ACCESS_DENIED","Acceso denegado");
        args.add(actor.userId());return "o.usuario_id=?";
    }
    private String pilotScope(AccessActor actor,List<Object> args){
        if(actor.role()==Role.ADMIN)return "TRUE";args.add(actor.userId());
        if(actor.role()==Role.PILOTO)return "p.usuario_id=?";
        return "EXISTS(SELECT 1 FROM tuctuc.asignacion_piloto sap JOIN tuctuc.linea sl ON sl.id=sap.linea_id JOIN tuctuc.propietario own ON own.id=sl.propietario_id WHERE sap.piloto_id=p.id AND sap.hasta IS NULL AND own.usuario_id=?)";
    }
    private String order(String sort,String alias){
        String value=sort==null?"nombre,asc":sort;String[] parts=value.split(",",-1);
        if(parts.length!=2||!List.of("nombre","id").contains(parts[0])||!List.of("asc","desc").contains(parts[1]))throw new com.tuctuc.common.api.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,"VALIDATION_ERROR","Ordenamiento no permitido");
        return alias+"."+parts[0]+" "+parts[1]+","+alias+".id";
    }
}
