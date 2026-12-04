package com.tuctuc.tuctucs;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class VehicleRepository {
    private final JdbcTemplate jdbc;
    public VehicleRepository(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public JdbcTemplate jdbc() { return jdbc; }
    static final String SELECT="SELECT v.*,lv.linea_id FROM tuctuc.tuc_tuc v LEFT JOIN tuctuc.linea_tuc_tuc lv ON lv.tuc_tuc_id=v.id AND lv.hasta IS NULL ";
    static final RowMapper<VehicleDtos.Vehicle> MAPPER=(r,n)->new VehicleDtos.Vehicle(r.getObject("id",UUID.class),r.getString("placa"),r.getString("marca"),r.getString("modelo"),r.getInt("anio"),r.getString("color"),r.getObject("propietario_id",UUID.class),r.getBoolean("activo"),r.getLong("version"),r.getObject("linea_id",UUID.class));
    public List<VehicleDtos.Vehicle> find(String where,Object...args){return jdbc.query(SELECT+where,MAPPER,args);}
}
