package com.tuctuc.lineas;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.security.AccessActor;
import com.tuctuc.common.security.CurrentActor;
import com.tuctuc.common.security.Role;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Scope fragments are constant SQL; only bound values come from request context. */
@Component
public class FleetAccess {
    private final CurrentActor current;
    public FleetAccess(CurrentActor current) { this.current=current; }
    public AccessActor actor() { return current.require(); }
    public AccessActor admin() {
        var actor=actor();
        if(actor.role()!=Role.ADMIN) throw new ApiException(HttpStatus.FORBIDDEN,"ACCESS_DENIED","Acceso denegado");
        return actor;
    }
    public String lineScope(AccessActor actor, List<Object> args, String alias) {
        if(actor.role()==Role.ADMIN) return "TRUE";
        args.add(actor.userId());
        if(actor.role()==Role.PROPIETARIO) return "EXISTS(SELECT 1 FROM tuctuc.propietario own WHERE own.id="+alias+".propietario_id AND own.usuario_id=?)";
        return "EXISTS(SELECT 1 FROM tuctuc.asignacion_piloto sap JOIN tuctuc.piloto sp ON sp.id=sap.piloto_id JOIN tuctuc.usuario su ON su.id=sp.usuario_id WHERE sap.linea_id="+alias+".id AND sap.hasta IS NULL AND sp.usuario_id=? AND su.activo)";
    }
    public String vehicleScope(AccessActor actor,List<Object> args,String alias) {
        if(actor.role()==Role.ADMIN) return "TRUE";
        args.add(actor.userId());
        if(actor.role()==Role.PROPIETARIO) return "EXISTS(SELECT 1 FROM tuctuc.propietario own WHERE own.id="+alias+".propietario_id AND own.usuario_id=?)";
        return "EXISTS(SELECT 1 FROM tuctuc.linea_tuc_tuc slv JOIN tuctuc.asignacion_piloto sap ON sap.linea_id=slv.linea_id AND sap.hasta IS NULL JOIN tuctuc.piloto sp ON sp.id=sap.piloto_id JOIN tuctuc.usuario su ON su.id=sp.usuario_id WHERE slv.tuc_tuc_id="+alias+".id AND slv.hasta IS NULL AND sp.usuario_id=? AND su.activo)";
    }
    public static void page(int page,int size) {
        if(page<0 || size<1 || size>100 || (long)page*size>Integer.MAX_VALUE) throw new ApiException(HttpStatus.BAD_REQUEST,"VALIDATION_ERROR","La paginación no es válida");
    }
    public static String text(String value) { return value==null?null:value.trim(); }
    public static String upper(String value) { return value.trim().toUpperCase(Locale.ROOT); }
    public static ApiException missing() { return new ApiException(HttpStatus.NOT_FOUND,"RESOURCE_NOT_FOUND","No se encontró el registro"); }
    public static ApiException conflict() { return new ApiException(HttpStatus.CONFLICT,"VERSION_CONFLICT","El registro cambió; actualiza los datos e inténtalo de nuevo"); }
}
