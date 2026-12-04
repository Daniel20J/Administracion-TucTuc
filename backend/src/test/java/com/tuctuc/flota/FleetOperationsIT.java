package com.tuctuc.flota;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.ids.UuidGenerator;
import com.tuctuc.common.security.AccessActor;
import com.tuctuc.common.security.CurrentActor;
import com.tuctuc.common.security.Role;
import com.tuctuc.lineas.FleetService;
import com.tuctuc.lineas.LineDtos;
import com.tuctuc.personas.PersonDtos;
import com.tuctuc.personas.PersonService;
import com.tuctuc.tuctucs.VehicleDtos;
import com.tuctuc.tuctucs.VehicleService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real PostgreSQL services and permissions; only the authenticated identity boundary is controlled. */
@Testcontainers
@SpringBootTest(properties={"tuctuc.security.jwt-secret=RjFfVGVzdF9LZXlfT25seV9Ob3RfUHJvZHVjdGlvbl9fMTIzNDU2Nzg5MA==", "tuctuc.security.cookie-secure=false"})
@AutoConfigureMockMvc
class FleetOperationsIT {
    @Container static final PostgreSQLContainer POSTGRES=new PostgreSQLContainer("postgres:16-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties){
        properties.add("spring.datasource.url",POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username",POSTGRES::getUsername);
        properties.add("spring.datasource.password",POSTGRES::getPassword);
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired UuidGenerator ids;
    @Autowired PersonService people;
    @Autowired FleetService fleet;
    @Autowired VehicleService vehicles;
    @Autowired MockMvc mvc;
    @MockitoBean CurrentActor current;
    private AccessActor admin;
    private UUID ownerUser,otherOwnerUser,pilotUser;
    private PersonDtos.Owner owner,otherOwner;
    private PersonDtos.Pilot pilot;

    @BeforeEach void prepare(){
        admin=new AccessActor(user(Role.ADMIN),ids.newId(),Role.ADMIN);act(admin);
        ownerUser=user(Role.PROPIETARIO);otherOwnerUser=user(Role.PROPIETARIO);pilotUser=user(Role.PILOTO);
        owner=people.createOwner(ids.newId(),new PersonDtos.CreateOwner(ownerUser,"Propietario propio",null));
        otherOwner=people.createOwner(ids.newId(),new PersonDtos.CreateOwner(otherOwnerUser,"Propietario ajeno",null));
        pilot=people.createPilot(ids.newId(),new PersonDtos.CreatePilot(pilotUser,"Piloto",null,"LIC-1",LocalDate.of(2025,1,1)));
    }

    @Test void vehicleReassignmentPreservesPilotHistoryAndExactlyTwoMunicipalityReceipts(){
        var line=line(owner.id());var first=vehicle(owner.id());var second=vehicle(owner.id());
        var linked=fleet.assignVehicle(line.id(),ids.newId(),new LineDtos.VehicleAssignment(first.id(),"Asignación inicial",line.version()));
        fleet.assignPilot(pilot.id(),ids.newId(),new LineDtos.PilotAssignment(line.id(),"Piloto inicial",pilot.version()));
        var before=fleet.get(line.id());UUID operation=ids.newId();var request=new LineDtos.VehicleAssignment(second.id(),"Reemplazo físico",before.version());
        var after=fleet.assignVehicle(line.id(),operation,request);
        assertEquals(pilot.id(),after.piloto().id());assertEquals(second.id(),after.tucTuc().id());assertEquals("OPERANDO",after.estadoOperativo());
        assertEquals(before.version()+1,after.version());
        var replay=fleet.assignVehicle(line.id(),operation,request);
        assertEquals(after.version(),replay.version());
        assertEquals(4,jdbc.queryForObject("SELECT count(*) FROM tuctuc.tarjeta_operaciones t JOIN tuctuc.linea_tuc_tuc a ON a.id=t.linea_tuc_tuc_id WHERE a.linea_id=?",Integer.class,line.id()));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM tuctuc.linea_tuc_tuc WHERE linea_id=? AND hasta IS NULL",Integer.class,line.id()));
        assertEquals(2,fleet.history(line.id()).asignacionesVehiculo().size());
        assertEquals(1,fleet.history(line.id()).asignacionesPiloto().size());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM tuctuc.linea_tuc_tuc WHERE linea_id=? AND hasta IS NOT NULL AND hasta>desde",Integer.class,line.id()));
    }

    @Test void wrongOwnerAndStaleVersionRollBackWithoutPartialAssignments(){
        var line=line(owner.id());var foreign=vehicle(otherOwner.id());
        var conflict=assertThrows(ApiException.class,()->fleet.assignVehicle(line.id(),ids.newId(),new LineDtos.VehicleAssignment(foreign.id(),"Inválida",line.version())));
        assertEquals(HttpStatus.CONFLICT,conflict.status());
        assertNull(fleet.get(line.id()).tucTuc());assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tuctuc.linea_tuc_tuc WHERE linea_id=?",Integer.class,line.id()));
        var changed=fleet.update(line.id(),ids.newId(),new LineDtos.Update(line.numero(),"Observación",line.version()));
        assertThrows(ApiException.class,()->fleet.update(line.id(),ids.newId(),new LineDtos.Update(line.numero(),"Obsoleta",line.version())));
        assertEquals("Observación",fleet.get(line.id()).observacion());assertEquals(changed.version(),fleet.get(line.id()).version());
    }

    @Test void failureOnSecondMunicipalityRollsBackAssignmentCardsVersionsAuditAndReceipt(){
        var line=line(owner.id());var previousVehicle=vehicle(owner.id());var replacement=vehicle(owner.id());
        fleet.assignVehicle(line.id(),ids.newId(),new LineDtos.VehicleAssignment(previousVehicle.id(),"Inicial",line.version()));
        fleet.assignPilot(pilot.id(),ids.newId(),new LineDtos.PilotAssignment(line.id(),"Piloto conservado",pilot.version()));
        var before=fleet.get(line.id());var oldVehicleBefore=vehicles.get(previousVehicle.id());
        long auditBefore=jdbc.queryForObject("SELECT count(*) FROM tuctuc.audit_log WHERE entity_type='linea' AND entity_id=?",Long.class,line.id());
        long stateBefore=jdbc.queryForObject("SELECT count(*) FROM tuctuc.linea_estado_historial WHERE linea_id=?",Long.class,line.id());
        UUID operation=ids.newId();String suffix=ids.newId().toString().replace("-","");
        String function="test_card_failure_"+suffix;String trigger="test_card_trigger_"+suffix;
        // Installed only in this disposable test database and limited to this test line.
        jdbc.execute("CREATE FUNCTION tuctuc."+function+"() RETURNS trigger LANGUAGE plpgsql AS $test$ BEGIN "
                +"IF NEW.municipio='FLORES' AND EXISTS(SELECT 1 FROM tuctuc.linea_tuc_tuc a WHERE a.id=NEW.linea_tuc_tuc_id AND a.linea_id='"+line.id()+"'::uuid) THEN "
                +"RAISE EXCEPTION 'test-only second municipality failure' USING ERRCODE='23514'; END IF; RETURN NEW; END; $test$");
        try{
            jdbc.execute("CREATE TRIGGER "+trigger+" BEFORE INSERT ON tuctuc.tarjeta_operaciones FOR EACH ROW EXECUTE FUNCTION tuctuc."+function+"()");
            assertThrows(DataIntegrityViolationException.class,()->fleet.assignVehicle(line.id(),operation,
                    new LineDtos.VehicleAssignment(replacement.id(),"Debe revertirse",before.version())));
        }finally{
            jdbc.execute("DROP TRIGGER IF EXISTS "+trigger+" ON tuctuc.tarjeta_operaciones");
            jdbc.execute("DROP FUNCTION tuctuc."+function+"()");
        }
        var after=fleet.get(line.id());
        assertEquals(before.version(),after.version());assertEquals(previousVehicle.id(),after.tucTuc().id());
        assertEquals(pilot.id(),after.piloto().id());
        assertEquals(oldVehicleBefore.version(),vehicles.get(previousVehicle.id()).version());
        assertEquals(replacement.version(),vehicles.get(replacement.id()).version());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM tuctuc.linea_tuc_tuc WHERE linea_id=?",Integer.class,line.id()));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM tuctuc.tarjeta_operaciones t JOIN tuctuc.linea_tuc_tuc a ON a.id=t.linea_tuc_tuc_id WHERE a.linea_id=?",Integer.class,line.id()));
        assertEquals(stateBefore,jdbc.queryForObject("SELECT count(*) FROM tuctuc.linea_estado_historial WHERE linea_id=?",Long.class,line.id()));
        assertEquals(auditBefore,jdbc.queryForObject("SELECT count(*) FROM tuctuc.audit_log WHERE entity_type='linea' AND entity_id=?",Long.class,line.id()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tuctuc.idempotency_record WHERE actor_id=? AND operation_id=?",Integer.class,admin.userId(),operation));
    }

    @Test void ownersAndPilotsCannotReadOrMutateForeignResources(){
        var own=line(owner.id());var foreign=line(otherOwner.id());var unit=vehicle(owner.id());
        fleet.assignVehicle(own.id(),ids.newId(),new LineDtos.VehicleAssignment(unit.id(),"Unidad",own.version()));
        fleet.assignPilot(pilot.id(),ids.newId(),new LineDtos.PilotAssignment(own.id(),"Piloto",pilot.version()));
        act(new AccessActor(ownerUser,ids.newId(),Role.PROPIETARIO));
        assertEquals(List.of(own.id()),fleet.list(0,100,null,null,null,null).items().stream().map(LineDtos.Line::id).toList());
        assertEquals(HttpStatus.NOT_FOUND,assertThrows(ApiException.class,()->fleet.get(foreign.id())).status());
        assertEquals(HttpStatus.FORBIDDEN,assertThrows(ApiException.class,()->fleet.create(ids.newId(),new LineDtos.Create("X",owner.id(),null))).status());
        act(new AccessActor(pilotUser,ids.newId(),Role.PILOTO));
        assertEquals(own.id(),fleet.get(own.id()).id());
        assertEquals(HttpStatus.NOT_FOUND,assertThrows(ApiException.class,()->fleet.get(foreign.id())).status());
        assertEquals(HttpStatus.FORBIDDEN,assertThrows(ApiException.class,()->vehicles.activation(unit.id(),ids.newId(),new VehicleDtos.Activation(false,"No autorizado",vehicles.get(unit.id()).version()))).status());
        assertEquals(HttpStatus.FORBIDDEN,assertThrows(ApiException.class,()->people.owners(0,20,null,null)).status());
        assertEquals(HttpStatus.FORBIDDEN,assertThrows(ApiException.class,()->fleet.history(own.id())).status());
    }

    @Test void ownerInactivationRetainsAssignmentsAndReactivationRestoresDerivedState(){
        var line=line(owner.id());var unit=vehicle(owner.id());
        fleet.assignVehicle(line.id(),ids.newId(),new LineDtos.VehicleAssignment(unit.id(),"Unidad",line.version()));
        fleet.assignPilot(pilot.id(),ids.newId(),new LineDtos.PilotAssignment(line.id(),"Piloto",pilot.version()));
        act(new AccessActor(ownerUser,ids.newId(),Role.PROPIETARIO));
        var inactive=vehicles.activation(unit.id(),ids.newId(),new VehicleDtos.Activation(false,"Avería grave",vehicles.get(unit.id()).version()));
        assertEquals("INACTIVO",fleet.get(line.id()).estadoOperativo());assertEquals(pilot.id(),fleet.get(line.id()).piloto().id());
        assertEquals(line.id(),inactive.lineaId());
        vehicles.activation(unit.id(),ids.newId(),new VehicleDtos.Activation(true,"Reparado",inactive.version()));
        assertEquals("OPERANDO",fleet.get(line.id()).estadoOperativo());
    }

    @Test void movingPilotChangesScopeImmediatelyAndUnassignmentRevokesAccountWithoutLiquidation(){
        var first=line(owner.id());var second=line(otherOwner.id());
        fleet.assignPilot(pilot.id(),ids.newId(),new LineDtos.PilotAssignment(first.id(),"Inicial",pilot.version()));
        fleet.assignPilot(pilot.id(),ids.newId(),new LineDtos.PilotAssignment(second.id(),"Traslado",people.pilot(pilot.id()).version()));
        act(new AccessActor(pilotUser,ids.newId(),Role.PILOTO));
        assertEquals(HttpStatus.NOT_FOUND,assertThrows(ApiException.class,()->fleet.get(first.id())).status());assertEquals(second.id(),fleet.get(second.id()).id());
        act(admin);
        UUID session=ids.newId();jdbc.update("INSERT INTO tuctuc.auth_session(id,usuario_id,expires_at) VALUES (?,?,CURRENT_TIMESTAMP+INTERVAL '1 day')",session,pilotUser);
        fleet.unassignPilot(pilot.id(),ids.newId(),new LineDtos.Unassignment("Fin de asignación",people.pilot(pilot.id()).version()));
        assertFalse(jdbc.queryForObject("SELECT activo FROM tuctuc.usuario WHERE id=?",Boolean.class,pilotUser));
        assertTrue(jdbc.queryForObject("SELECT revoked_at IS NOT NULL FROM tuctuc.auth_session WHERE id=?",Boolean.class,session));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tuctuc.asignacion_piloto WHERE piloto_id=? AND hasta IS NULL",Integer.class,pilot.id()));
        assertNull(jdbc.queryForObject("SELECT to_regclass('tuctuc.liquidacion_piloto')",String.class));
    }

    @Test void idempotencyRejectsChangedPayloadAndMutationDtosRejectOwnershipChanges()throws Exception{
        UUID operation=ids.newId();var request=new LineDtos.Create("L-"+ids.newId().toString().substring(0,20),owner.id(),null);
        var created=fleet.create(operation,request);
        assertEquals(created.id(),fleet.create(operation,request).id());
        var different=new LineDtos.Create(request.numero()+"X",owner.id(),null);
        assertEquals("IDEMPOTENCY_KEY_REUSED",assertThrows(ApiException.class,()->fleet.create(operation,different)).code());
        var authentication=new UsernamePasswordAuthenticationToken(admin,"unused",List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        mvc.perform(put("/api/v1/lineas/"+created.id()).with(authentication(authentication)).with(csrf())
                .header("Idempotency-Key",ids.newId()).contentType("application/json")
                .content("{\"numero\":\"L-UPDATED\",\"version\":0,\"propietarioId\":\""+otherOwner.id()+"\"}"))
                .andExpect(status().isBadRequest());
        assertEquals(owner.id(),fleet.get(created.id()).propietarioId());
        mvc.perform(post("/api/v1/lineas").with(authentication(authentication)).with(csrf())
                .contentType("application/json").content("{\"numero\":\"SIN-CLAVE\",\"propietarioId\":\""+owner.id()+"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test void concurrentAssignmentsCannotPlaceOneVehicleOnTwoLines()throws Exception{
        var first=line(owner.id());var second=line(owner.id());var vehicle=vehicle(owner.id());
        var ready=new CountDownLatch(2);var start=new CountDownLatch(1);
        try(var workers=Executors.newFixedThreadPool(2)){
            Callable<String> assignFirst=()->claim(first,vehicle.id(),ready,start);
            Callable<String> assignSecond=()->claim(second,vehicle.id(),ready,start);
            var a=workers.submit(assignFirst);var b=workers.submit(assignSecond);
            assertTrue(ready.await(10,TimeUnit.SECONDS));start.countDown();
            var outcomes=List.of(a.get(30,TimeUnit.SECONDS),b.get(30,TimeUnit.SECONDS));
            assertEquals(1,outcomes.stream().filter("ASSIGNED"::equals).count());
            assertEquals(1,outcomes.stream().filter("409"::equals).count());
        }finally{start.countDown();}
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM tuctuc.linea_tuc_tuc WHERE tuc_tuc_id=? AND hasta IS NULL",Integer.class,vehicle.id()));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM tuctuc.tarjeta_operaciones t JOIN tuctuc.linea_tuc_tuc a ON a.id=t.linea_tuc_tuc_id WHERE a.tuc_tuc_id=?",Integer.class,vehicle.id()));
    }

    @Test void concurrentPilotAssignAndUnassignUseOneLockOrderAndPreserveAccountState()throws Exception{
        var first=line(owner.id());var target=line(owner.id());
        fleet.assignPilot(pilot.id(),ids.newId(),new LineDtos.PilotAssignment(first.id(),"Inicial",pilot.version()));
        long version=people.pilot(pilot.id()).version();
        var ready=new CountDownLatch(2);var start=new CountDownLatch(1);
        List<String> outcomes;
        try(var workers=Executors.newFixedThreadPool(2)){
            var assign=workers.submit(()->pilotTransition(true,target.id(),version,ready,start));
            var unassign=workers.submit(()->pilotTransition(false,target.id(),version,ready,start));
            assertTrue(ready.await(10,TimeUnit.SECONDS));start.countDown();
            outcomes=List.of(assign.get(30,TimeUnit.SECONDS),unassign.get(30,TimeUnit.SECONDS));
            assertEquals(1,outcomes.stream().filter(value->value.equals("ASSIGNED")||value.equals("UNASSIGNED")).count());
            assertEquals(1,outcomes.stream().filter(value->value.equals("409")||value.equals("422")).count());
        }finally{start.countDown();}
        boolean active=jdbc.queryForObject("SELECT activo FROM tuctuc.usuario WHERE id=?",Boolean.class,pilotUser);
        if(outcomes.contains("ASSIGNED")){
            assertTrue(active);assertEquals(target.id(),people.pilot(pilot.id()).lineaId());
        }else{
            assertFalse(active);assertNull(people.pilot(pilot.id()).lineaId());
        }
        assertEquals(version+1,people.pilot(pilot.id()).version());
    }

    private String pilotTransition(boolean assign,UUID target,long version,CountDownLatch ready,CountDownLatch start)throws Exception{
        ready.countDown();assertTrue(start.await(10,TimeUnit.SECONDS));
        try{
            if(assign){fleet.assignPilot(pilot.id(),ids.newId(),new LineDtos.PilotAssignment(target,"Traslado concurrente",version));return "ASSIGNED";}
            fleet.unassignPilot(pilot.id(),ids.newId(),new LineDtos.Unassignment("Cierre concurrente",version));return "UNASSIGNED";
        }catch(ApiException rejected){return Integer.toString(rejected.status().value());}
    }

    private String claim(LineDtos.Line line,UUID vehicle,CountDownLatch ready,CountDownLatch start)throws Exception{
        ready.countDown();assertTrue(start.await(10,TimeUnit.SECONDS));
        try{fleet.assignVehicle(line.id(),ids.newId(),new LineDtos.VehicleAssignment(vehicle,"Concurrente",line.version()));return "ASSIGNED";}
        catch(ApiException rejected){return Integer.toString(rejected.status().value());}
    }

    private UUID user(Role role){UUID id=ids.newId();String name="u"+id.toString().replace("-","");jdbc.update("INSERT INTO tuctuc.usuario(id,username,email,password_hash,rol) VALUES (?,?,?,?,?)",id,name,name+"@example.test","test-only-not-a-login-credential",role.name());return id;}
    private LineDtos.Line line(UUID ownerId){return fleet.create(ids.newId(),new LineDtos.Create("L"+ids.newId().toString().replace("-","").substring(0,20),ownerId,null));}
    private VehicleDtos.Vehicle vehicle(UUID ownerId){return vehicles.create(ids.newId(),new VehicleDtos.Create("M"+ids.newId().toString().replace("-","").substring(10,23),"Bajaj","RE",2025,"Blanco",ownerId));}
    private void act(AccessActor actor){when(current.require()).thenReturn(actor);when(current.requireAdmin()).thenReturn(actor);}
}
