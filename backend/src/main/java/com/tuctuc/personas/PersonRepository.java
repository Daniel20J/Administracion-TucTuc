package com.tuctuc.personas;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class PersonRepository {
    private final JdbcTemplate jdbc;
    public PersonRepository(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public JdbcTemplate jdbc() { return jdbc; }
    static final String PILOT_SELECT="SELECT p.*, u.activo, ap.linea_id FROM tuctuc.piloto p JOIN tuctuc.usuario u ON u.id=p.usuario_id LEFT JOIN tuctuc.asignacion_piloto ap ON ap.piloto_id=p.id AND ap.hasta IS NULL";
    static final RowMapper<PersonDtos.Owner> OWNER=(r,n)->new PersonDtos.Owner(r.getObject("id",UUID.class),r.getObject("usuario_id",UUID.class),r.getString("nombre"),r.getString("telefono"),r.getLong("version"));
    static final RowMapper<PersonDtos.Pilot> PILOT=(r,n)->pilot(r);
    private static PersonDtos.Pilot pilot(ResultSet r) throws SQLException {
        return new PersonDtos.Pilot(r.getObject("id",UUID.class),r.getObject("usuario_id",UUID.class),r.getString("nombre"),r.getString("telefono"),r.getString("licencia"),r.getObject("fecha_ingreso",java.time.LocalDate.class),r.getBoolean("activo"),r.getLong("version"),r.getObject("linea_id",UUID.class));
    }
    public List<PersonDtos.Owner> owners(String where,Object...args) { return jdbc.query("SELECT o.* FROM tuctuc.propietario o "+where,OWNER,args); }
    public List<PersonDtos.Pilot> pilots(String where,Object...args) { return jdbc.query(PILOT_SELECT+" "+where,PILOT,args); }
}
