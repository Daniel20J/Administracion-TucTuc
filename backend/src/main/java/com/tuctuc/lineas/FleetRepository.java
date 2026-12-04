package com.tuctuc.lineas;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
public class FleetRepository {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    public FleetRepository(JdbcTemplate jdbc,ObjectMapper json){this.jdbc=jdbc;this.json=json;}
    public JdbcTemplate jdbc() { return jdbc; }
    static final String JOINS="""
             FROM tuctuc.linea l
             LEFT JOIN tuctuc.linea_tuc_tuc lv ON lv.linea_id=l.id AND lv.hasta IS NULL
             LEFT JOIN tuctuc.tuc_tuc v ON v.id=lv.tuc_tuc_id
             LEFT JOIN tuctuc.asignacion_piloto ap ON ap.linea_id=l.id AND ap.hasta IS NULL
             LEFT JOIN tuctuc.piloto p ON p.id=ap.piloto_id
             LEFT JOIN tuctuc.usuario pu ON pu.id=p.usuario_id
            """;
    static final String STATE="CASE WHEN v.id IS NULL THEN 'SIN_VEHICULO' WHEN NOT v.activo THEN 'INACTIVO' WHEN p.id IS NULL OR NOT pu.activo THEN 'SIN_PILOTO' WHEN l.causa_manual IS NOT NULL THEN l.causa_manual ELSE 'OPERANDO' END";
    static final String SELECT="""
            SELECT l.*,p.id AS piloto_id,p.nombre AS piloto_nombre,p.usuario_id AS piloto_usuario_id,
            pu.activo AS piloto_activo,v.id AS vehiculo_id,v.placa,v.marca,v.modelo,v.activo AS vehiculo_activo,
            """+STATE+" AS estado_operativo "+JOINS;
    List<LineDtos.Line> lines(String where,Object...args){return jdbc.query(SELECT+where,this::line,args);}
    private LineDtos.Line line(ResultSet r,int n)throws SQLException{
        UUID pilotId=r.getObject("piloto_id",UUID.class),vehicleId=r.getObject("vehiculo_id",UUID.class);
        var pilot=pilotId==null?null:new LineDtos.PilotSummary(pilotId,r.getString("piloto_nombre"),r.getObject("piloto_usuario_id",UUID.class));
        var vehicle=vehicleId==null?null:new LineDtos.VehicleSummary(vehicleId,r.getString("placa"),r.getString("marca"),r.getString("modelo"),r.getBoolean("vehiculo_activo"));
        var causes=new ArrayList<String>();
        if(vehicleId==null)causes.add("SIN_VEHICULO");
        if(vehicleId!=null&&!r.getBoolean("vehiculo_activo"))causes.add("INACTIVO");
        if(pilotId==null||!r.getBoolean("piloto_activo"))causes.add("SIN_PILOTO");
        if(r.getString("causa_manual")!=null)causes.add(r.getString("causa_manual"));
        return new LineDtos.Line(r.getObject("id",UUID.class),r.getString("numero"),r.getObject("propietario_id",UUID.class),r.getString("observacion"),r.getLong("version"),pilot,vehicle,r.getString("estado_operativo"),List.copyOf(causes));
    }
    LineDtos.History history(UUID id){
        List<LineDtos.AssignmentHistory> vehicles=jdbc.query("""
                SELECT a.*,v.placa AS referencia FROM tuctuc.linea_tuc_tuc a JOIN tuctuc.tuc_tuc v ON v.id=a.tuc_tuc_id
                WHERE a.linea_id=? ORDER BY a.desde DESC,a.id
                """,(r,n)->new LineDtos.AssignmentHistory(r.getObject("id",UUID.class),r.getObject("tuc_tuc_id",UUID.class),r.getString("referencia"),instant(r,"desde"),instant(r,"hasta"),r.getString("motivo")),id);
        List<LineDtos.AssignmentHistory> pilots=jdbc.query("""
                SELECT a.*,p.nombre AS referencia FROM tuctuc.asignacion_piloto a JOIN tuctuc.piloto p ON p.id=a.piloto_id
                WHERE a.linea_id=? ORDER BY a.desde DESC,a.id
                """,(r,n)->new LineDtos.AssignmentHistory(r.getObject("id",UUID.class),r.getObject("piloto_id",UUID.class),r.getString("referencia"),instant(r,"desde"),instant(r,"hasta"),r.getString("motivo")),id);
        List<LineDtos.StateHistory> states=jdbc.query("SELECT * FROM tuctuc.linea_estado_historial WHERE linea_id=? ORDER BY desde DESC,id",(r,n)->
                new LineDtos.StateHistory(r.getObject("id",UUID.class),r.getString("estado"),instant(r,"desde"),instant(r,"hasta"),r.getString("motivo"),List.of(json.readValue(r.getString("causas_snapshot"),String[].class))),id);
        return new LineDtos.History(vehicles,pilots,states);
    }
    static Instant instant(ResultSet r,String name)throws SQLException{OffsetDateTime value=r.getObject(name,OffsetDateTime.class);return value==null?null:value.toInstant();}
}
