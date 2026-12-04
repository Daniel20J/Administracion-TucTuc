package com.tuctuc.cuotas.operaciones;

import com.tuctuc.common.money.Amounts;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class QuotaLedgerRepository {
    private final JdbcTemplate jdbc;
    public QuotaLedgerRepository(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public void lockFleet() { jdbc.queryForList("SELECT pg_advisory_xact_lock(74012001)"); }
    public void lockLine(UUID id) { jdbc.queryForList("SELECT id FROM tuctuc.linea WHERE id=? FOR UPDATE",id); }
    public boolean pilotBelongs(UUID line,UUID pilot) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM tuctuc.asignacion_piloto WHERE linea_id=? AND piloto_id=? AND hasta IS NULL)
              OR EXISTS(SELECT 1 FROM tuctuc.cuota_diaria WHERE linea_id=? AND piloto_id=?)
            """,Boolean.class,line,pilot,line,pilot));
    }
    public List<Quota> debt(UUID line,UUID pilot,LocalDate until,List<UUID> selected,boolean lock) {
        var args=new ArrayList<Object>(List.of(line,pilot,until));
        String filter="";
        if(selected!=null){filter=" AND id IN ("+String.join(",",Collections.nCopies(selected.size(),"?"))+")";args.addAll(selected);}
        return jdbc.query("SELECT * FROM tuctuc.cuota_diaria WHERE linea_id=? AND piloto_id=? AND fecha<=? AND estado IN ('PENDIENTE','PARCIAL') AND monto_exigible>monto_pagado"+filter+" ORDER BY fecha,id"+(lock?" FOR UPDATE":""),
                (row,index)->quota(row),args.toArray());
    }
    public Optional<Quota> quota(UUID id,boolean lock) {
        return jdbc.query("SELECT * FROM tuctuc.cuota_diaria WHERE id=?"+(lock?" FOR UPDATE":""),(row,index)->quota(row),id).stream().findFirst();
    }
    public List<Quota> range(UUID line,LocalDate from,LocalDate until) {
        return jdbc.query("SELECT * FROM tuctuc.cuota_diaria WHERE linea_id=? AND fecha BETWEEN ? AND ? ORDER BY fecha,id FOR UPDATE",(row,index)->quota(row),line,from,until);
    }
    private static Quota quota(ResultSet row)throws SQLException {
        return new Quota(row.getObject("id",UUID.class),row.getObject("linea_id",UUID.class),row.getObject("piloto_id",UUID.class),
                row.getObject("fecha",LocalDate.class),row.getBigDecimal("monto_esperado"),row.getBigDecimal("monto_exigible"),row.getBigDecimal("monto_pagado"),row.getString("estado"),row.getLong("version"));
    }
    public record Quota(UUID id,UUID line,UUID pilot,LocalDate date,BigDecimal expected,BigDecimal due,BigDecimal paid,String state,long version) {
        public BigDecimal balance(){return due.subtract(paid);}
    }
    public Optional<PaymentRow> payment(UUID id,boolean lock) {
        return jdbc.query("SELECT * FROM tuctuc.pago_cuota WHERE id=?"+(lock?" FOR UPDATE":""),(row,index)->new PaymentRow(row.getObject("id",UUID.class),row.getObject("linea_id",UUID.class),row.getObject("piloto_id",UUID.class),row.getObject("fecha_pago",LocalDate.class),row.getBigDecimal("monto_recibido"),row.getBigDecimal("monto_sin_aplicar"),row.getString("estado"),row.getLong("version")),id).stream().findFirst();
    }
    public record PaymentRow(UUID id,UUID line,UUID pilot,LocalDate date,BigDecimal received,BigDecimal available,String state,long version) { }
    public void insertPayment(UUID id,QuotaOperationDtos.Payment input,UUID actor,BigDecimal available) {
        jdbc.update("INSERT INTO tuctuc.pago_cuota(id,linea_id,piloto_id,fecha_pago,monto_recibido,monto_sin_aplicar,metodo,recibido_por,observacion) VALUES (?,?,?,?,?,?,?,?,?)",id,input.lineaId(),input.pilotoId(),input.fechaPago(),Amounts.parsePositive(input.monto()),available,input.metodo(),actor,text(input.observacion()));
    }
    public void insertApplication(UUID id,UUID payment,UUID quota,BigDecimal amount,String origin,UUID actor,Instant now,LocalDate date,UUID operation,String observation) {
        jdbc.update("INSERT INTO tuctuc.pago_cuota_aplicacion(id,pago_id,cuota_id,monto,origen,aplicado_por,aplicado_en,fecha_aplicacion,operation_id,observacion) VALUES (?,?,?,?,?,?,?,?,?,?)",id,payment,quota,amount,origin,actor,Timestamp.from(now),date,operation,text(observation));
    }
    public void useAdvance(UUID id,BigDecimal remainder,long version) {
        jdbc.update("UPDATE tuctuc.pago_cuota SET monto_sin_aplicar=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=? AND version=?",remainder,id,version);
    }
    public void reverse(UUID id,UUID actor,String reason,Instant now) {
        jdbc.update("UPDATE tuctuc.pago_cuota SET estado='REVERTIDO',monto_sin_aplicar=0,revertido_por=?,motivo_reversion=?,revertido_en=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=?",actor,reason.trim(),Timestamp.from(now),id);
    }
    public List<UUID> paymentQuotas(UUID id) {
        return jdbc.query("SELECT DISTINCT cuota_id FROM tuctuc.pago_cuota_aplicacion WHERE pago_id=? ORDER BY cuota_id",(row,index)->row.getObject(1,UUID.class),id);
    }
    public void recompute(UUID id) {
        jdbc.update("""
            WITH applications AS (
              SELECT COALESCE(sum(a.monto),0) total,MAX(a.fecha_aplicacion) covered FROM tuctuc.pago_cuota_aplicacion a
              JOIN tuctuc.pago_cuota p ON p.id=a.pago_id WHERE a.cuota_id=? AND p.estado='CONFIRMADO'
            )
            UPDATE tuctuc.cuota_diaria q SET monto_pagado=a.total,
              estado=CASE WHEN q.estado='EXONERADA' THEN 'EXONERADA' WHEN a.total=q.monto_exigible THEN 'ENTREGADA' WHEN a.total>0 THEN 'PARCIAL' ELSE 'PENDIENTE' END,
              fecha_cubierta=CASE WHEN q.estado<>'EXONERADA' AND a.total=q.monto_exigible THEN a.covered ELSE NULL END,
              updated_at=CURRENT_TIMESTAMP,version=version+1 FROM applications a WHERE q.id=?
            """,id,id);
    }
    public Reason reason(UUID id) {
        return jdbc.query("SELECT id,nombre,exonera,cuenta_dia_trabajado,activo FROM tuctuc.motivo_no_entrega WHERE id=? FOR SHARE",(row,index)->new Reason(row.getObject("id",UUID.class),row.getString("nombre"),row.getBoolean("exonera"),row.getBoolean("cuenta_dia_trabajado"),row.getBoolean("activo")),id).stream().findFirst().orElse(null);
    }
    public record Reason(UUID id,String name,boolean exempts,boolean counts,boolean active) { }
    public void insertBatch(UUID id,QuotaOperationDtos.Exempt request,Reason reason,UUID actor) {
        jdbc.update("INSERT INTO tuctuc.cuota_exoneracion_lote(id,linea_id,desde,hasta,motivo_id,motivo_nombre,motivo_exonera,motivo_cuenta_dia_trabajado,observacion,registrado_por) VALUES (?,?,?,?,?,?,?,?,?,?)",id,request.lineaId(),request.desde(),request.hasta(),reason.id(),reason.name(),reason.exempts(),reason.counts(),text(request.observacion()),actor);
    }
    public void adjust(Quota old,BigDecimal due,Reason reason,String observation,UUID actor,UUID operation,UUID event,UUID batch) {
        jdbc.update("INSERT INTO tuctuc.cuota_ajuste(id,cuota_id,monto_exigible_anterior,monto_exigible_nuevo,motivo_id,motivo_nombre,motivo_exonera,motivo_cuenta_dia_trabajado,observacion,registrado_por,operation_id,version_anterior,version_nueva) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",event,old.id(),old.due(),due,reason.id(),reason.name(),reason.exempts(),reason.counts(),text(observation),actor,operation,old.version(),old.version()+1);
        String state=due.signum()==0?"EXONERADA":"PENDIENTE";
        jdbc.update("UPDATE tuctuc.cuota_diaria SET monto_exigible=?,estado=?,fecha_cubierta=NULL,motivo_id=?,motivo_nombre=?,motivo_exonera=?,motivo_cuenta_dia_trabajado=?,observacion=?,exoneracion_lote_id=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=?",due,state,reason.id(),reason.name(),reason.exempts(),reason.counts(),text(observation),batch,old.id());
    }
    public void annotate(UUID id,Reason reason,String observation) {
        jdbc.update("UPDATE tuctuc.cuota_diaria SET motivo_id=?,motivo_nombre=?,motivo_exonera=?,motivo_cuenta_dia_trabajado=?,observacion=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=?",reason.id(),reason.name(),reason.exempts(),reason.counts(),text(observation),id);
    }
    public Optional<Batch> batch(UUID id) {
        return jdbc.query("SELECT id,linea_id,desde,hasta FROM tuctuc.cuota_exoneracion_lote WHERE id=?",(row,index)->new Batch(row.getObject("id",UUID.class),row.getObject("linea_id",UUID.class),row.getObject("desde",LocalDate.class),row.getObject("hasta",LocalDate.class)),id).stream().findFirst();
    }
    public record Batch(UUID id,UUID line,LocalDate from,LocalDate until) { }
    public List<UUID> batchQuotas(UUID id) { return jdbc.query("SELECT id FROM tuctuc.cuota_diaria WHERE exoneracion_lote_id=? ORDER BY fecha,id",(row,index)->row.getObject(1,UUID.class),id); }
    static String text(String value) { return value==null||value.isBlank()?null:value.trim(); }
}
