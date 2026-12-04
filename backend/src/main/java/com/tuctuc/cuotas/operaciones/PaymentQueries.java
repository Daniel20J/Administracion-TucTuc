package com.tuctuc.cuotas.operaciones;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.api.PageResponse;
import com.tuctuc.common.money.Amounts;
import com.tuctuc.cuotas.QuotaScope;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentQueries {
    private final JdbcTemplate jdbc;
    private final QuotaScope scope;
    public PaymentQueries(JdbcTemplate jdbc,QuotaScope scope){this.jdbc=jdbc;this.scope=scope;}
    private static final String HEADER="SELECT p.*,l.numero numero_linea,pilot.nombre piloto_nombre,CASE WHEN p.estado='CONFIRMADO' THEN (SELECT COALESCE(sum(a.monto),0) FROM tuctuc.pago_cuota_aplicacion a WHERE a.pago_id=p.id) ELSE 0 END monto_aplicado FROM tuctuc.pago_cuota p JOIN tuctuc.linea l ON l.id=p.linea_id JOIN tuctuc.piloto pilot ON pilot.id=p.piloto_id";

    @Transactional(readOnly=true)
    public PaymentDto requireDto(UUID id){
        scope.requirePayment(id,scope.actor());
        var row=jdbc.query(HEADER+" WHERE p.id=?",(r,i)->header(r),id).stream().findFirst().orElseThrow(PaymentQueries::missing);
        return row.dto(applications(List.of(id)).getOrDefault(id,List.of()));
    }
    @Transactional(readOnly=true)
    public PageResponse<PaymentDto> list(UUID line,UUID pilot,int page,int size){
        if(page<0||size<1||size>100)throw new ApiException(HttpStatus.BAD_REQUEST,"VALIDATION_ERROR","La paginación no es válida");
        var actor=scope.actor();if(line!=null)scope.requireLine(line,actor);
        var args=new ArrayList<Object>();String where=" WHERE "+scope.paymentClause(actor,args,"p","l");
        if(line!=null){where+=" AND p.linea_id=?";args.add(line);}if(pilot!=null){where+=" AND p.piloto_id=?";args.add(pilot);}
        long total=jdbc.queryForObject("SELECT count(*) FROM tuctuc.pago_cuota p JOIN tuctuc.linea l ON l.id=p.linea_id"+where,Long.class,args.toArray());
        args.add(size);args.add((long)page*size);
        var headers=jdbc.query(HEADER+where+" ORDER BY p.fecha_pago DESC,p.id DESC LIMIT ? OFFSET ?",(r,i)->header(r),args.toArray());
        var apps=applications(headers.stream().map(PaymentHeader::id).toList());
        return PageResponse.of(headers.stream().map(h->h.dto(apps.getOrDefault(h.id(),List.of()))).toList(),page,size,total);
    }
    private Map<UUID,List<PaymentDto.Application>> applications(List<UUID> ids){
        var grouped=new HashMap<UUID,List<PaymentDto.Application>>();if(ids.isEmpty())return grouped;
        String placeholders=String.join(",",Collections.nCopies(ids.size(),"?"));
        jdbc.query("SELECT a.*,q.fecha FROM tuctuc.pago_cuota_aplicacion a JOIN tuctuc.cuota_diaria q ON q.id=a.cuota_id WHERE a.pago_id IN ("+placeholders+") ORDER BY a.aplicado_en,a.id",
                r->{UUID payment=r.getObject("pago_id",UUID.class);grouped.computeIfAbsent(payment,ignored->new ArrayList<>()).add(new PaymentDto.Application(r.getObject("id",UUID.class),r.getObject("cuota_id",UUID.class),r.getObject("fecha",LocalDate.class),Amounts.format(r.getBigDecimal("monto")),r.getString("origen"),r.getTimestamp("aplicado_en").toInstant()));},ids.toArray());
        return grouped;
    }
    private static PaymentHeader header(ResultSet row)throws SQLException{
        var reversed=row.getTimestamp("revertido_en");
        return new PaymentHeader(row.getObject("id",UUID.class),row.getObject("linea_id",UUID.class),row.getObject("piloto_id",UUID.class),row.getObject("fecha_pago",LocalDate.class),Amounts.format(row.getBigDecimal("monto_recibido")),Amounts.format(row.getBigDecimal("monto_aplicado")),Amounts.format(row.getBigDecimal("monto_sin_aplicar")),row.getString("metodo"),row.getString("estado"),row.getString("observacion"),row.getLong("version"),row.getString("motivo_reversion"),reversed==null?null:reversed.toInstant(),row.getString("numero_linea"),row.getString("piloto_nombre"));
    }
    private record PaymentHeader(UUID id,UUID line,UUID pilot,LocalDate date,String received,String applied,String available,String method,String state,String observation,long version,String reversalReason,Instant reversedAt,String lineNumber,String pilotName){
        PaymentDto dto(List<PaymentDto.Application> apps){return new PaymentDto(id,line,pilot,date,received,applied,available,method,state,observation,version,List.copyOf(apps),reversedAt==null?null:new PaymentDto.Reversal(reversalReason,reversedAt),lineNumber,pilotName);}
    }
    private static ApiException missing(){return new ApiException(HttpStatus.NOT_FOUND,"RESOURCE_NOT_FOUND","Registro no encontrado");}
}
