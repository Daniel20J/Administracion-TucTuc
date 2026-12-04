package com.tuctuc.cuotas;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.cuotas.operaciones.QuotaOperationDtos;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import static org.junit.jupiter.api.Assertions.*;

class QuotaExemptionsIT extends QuotaLedgerTestSupport {
    @Test void batchReadReturnsOnlyItsOrderedQuotasAndPreservesOwnerAndPilotBoundaries(){
        var expected=new java.util.ArrayList<UUID>();
        for(int day=1;day<=18;day++)expected.add(quota(own,today.minusDays(day)));
        java.util.Collections.reverse(expected);
        UUID unrelated=quota(foreign,today.minusDays(1)),exempting=reason(true);
        var batch=operations.exempt(ids.newId(),new QuotaOperationDtos.Exempt(own.line(),today.minusDays(18),today.minusDays(1),exempting,"Lote ordenado"));
        var other=operations.exempt(ids.newId(),new QuotaOperationDtos.Exempt(foreign.line(),today.minusDays(1),today.minusDays(1),exempting,"Otro propietario"));
        act(new com.tuctuc.common.security.AccessActor(own.ownerUser(),ids.newId(),com.tuctuc.common.security.Role.PROPIETARIO));
        var result=operations.exemption(batch.id());
        assertEquals(expected,result.cuotas().stream().map(QuotaDto::id).toList());
        assertTrue(result.cuotas().stream().allMatch(row->row.lineaId().equals(own.line())&&row.pilotoId().equals(own.pilot())&&row.estado().equals("EXONERADA")));
        assertFalse(result.cuotas().stream().anyMatch(row->row.id().equals(unrelated)));
        var denied=assertThrows(ApiException.class,()->operations.exemption(other.id()));
        assertEquals(org.springframework.http.HttpStatus.NOT_FOUND,denied.status());
        act(new com.tuctuc.common.security.AccessActor(own.pilotUser(),ids.newId(),com.tuctuc.common.security.Role.PILOTO));
        assertEquals(org.springframework.http.HttpStatus.FORBIDDEN,assertThrows(ApiException.class,()->operations.exemption(batch.id())).status());
    }
    @Test void explicitPartialAdjustmentPreserves110OriginalThen50PaymentFullyCoversDebt(){
        UUID quota=quota(own,today.minusDays(1));UUID reason=reason(true);UUID op=ids.newId();
        var input=new QuotaOperationDtos.Adjust("50.00",reason,"Servicio parcial autorizado",0L);
        var changed=operations.adjust(quota,op,input);
        assertEquals("110.00",changed.montoEsperado());assertEquals("50.00",changed.montoExigible());assertEquals("60.00",changed.montoExonerado());assertEquals("50.00",changed.saldo());
        assertEquals(changed.version(),operations.adjust(quota,op,input).version());
        var payment=operations.pay(ids.newId(),payment(own,"50.00",today));var covered=queries.requireDto(quota);
        assertEquals("ENTREGADA",covered.estado());assertEquals("0.00",covered.saldo());assertEquals("50.00",covered.montoPagado());assertEquals("110.00",covered.montoEsperado());
        assertThrows(ApiException.class,()->operations.adjust(quota,ids.newId(),new QuotaOperationDtos.Adjust("25.00",reason,null,covered.version())));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_ajuste WHERE cuota_id=?",Integer.class,quota));
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE tuctuc.cuota_diaria SET monto_esperado=50 WHERE id=?",quota));
        operations.reverse(payment.id(),ids.newId(),new QuotaOperationDtos.Reverse("Corregir pago sin perder ajuste",payment.version()));
        assertEquals("50.00",queries.requireDto(quota).saldo());assertEquals("110.00",queries.requireDto(quota).montoEsperado());
    }
    @Test void paidQuotaRequiresFullReversalAndBatchFailureNeverPartiallyExempts(){
        UUID first=quota(own,today.minusDays(3)),second=quota(own,today.minusDays(2)),reason=reason(true);
        var paid=operations.pay(ids.newId(),payment(own,"50.00",today));UUID op=ids.newId();
        var batch=new QuotaOperationDtos.Exempt(own.line(),today.minusDays(3),today.minusDays(2),reason,"Taller autorizado");
        assertThrows(ApiException.class,()->operations.exempt(op,batch));assertEquals(0,receipt(op));assertEquals("PENDIENTE",queries.requireDto(second).estado());assertEquals("PARCIAL",queries.requireDto(first).estado());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_exoneracion_lote WHERE linea_id=?",Integer.class,own.line()));
        operations.reverse(paid.id(),ids.newId(),new QuotaOperationDtos.Reverse("Revertir antes de exonerar",0L));
        var result=operations.exempt(op,batch);assertEquals(2,result.cuotas().size());
        for(var row:result.cuotas()){assertEquals("EXONERADA",row.estado());assertEquals("110.00",row.montoEsperado());assertEquals("0.00",row.montoExigible());assertEquals("0.00",row.montoPagado());assertNull(row.fechaCubierta());}
        assertEquals(result.id(),operations.exempt(op,batch).id());
        assertEquals(1,payments.requireDto(paid.id()).aplicaciones().size());
    }
    @Test void zeroAdjustmentIsExemptionAndCatalogEditDoesNotChangeSnapshot(){
        UUID quota=quota(own,today.minusDays(1)),reason=reason(true);
        var result=operations.adjust(quota,ids.newId(),new QuotaOperationDtos.Adjust("0.00",reason,"No se trabajó",0L));
        assertEquals("EXONERADA",result.estado());assertNull(result.fechaCubierta());assertEquals("0.00",result.montoPagado());
        String snapshot=result.motivo();jdbc.update("UPDATE tuctuc.motivo_no_entrega SET nombre=?,cuenta_dia_trabajado=true,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=?","Nombre cambiado "+ids.newId(),reason);
        assertEquals(snapshot,queries.requireDto(quota).motivo());
        assertFalse(jdbc.queryForObject("SELECT motivo_cuenta_dia_trabajado FROM tuctuc.cuota_diaria WHERE id=?",Boolean.class,quota));
        assertThrows(ApiException.class,()->operations.annotate(quota,ids.newId(),new QuotaOperationDtos.Annotate(reason(false),null,result.version())));
    }
    @Test void annotationDoesNotWaiveMoneyOrRewriteOriginalAndCannotUseExemptingReason(){
        UUID quota=quota(own,today.minusDays(1));UUID plain=reason(false),exempt=reason(true);
        var row=operations.annotate(quota,ids.newId(),new QuotaOperationDtos.Annotate(plain,"No entregó",0L));
        assertEquals("PENDIENTE",row.estado());assertEquals("110.00",row.saldo());assertEquals("110.00",row.montoEsperado());
        assertThrows(ApiException.class,()->operations.annotate(quota,ids.newId(),new QuotaOperationDtos.Annotate(exempt,null,row.version())));
        assertThrows(ApiException.class,()->operations.adjust(quota,ids.newId(),new QuotaOperationDtos.Adjust("120.00",exempt,null,row.version())));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_ajuste WHERE cuota_id=?",Integer.class,quota));
    }
    @Test void emptyFutureOrOverlongRangeDoesNotGenerateObligations(){
        UUID reason=reason(true);
        for(var request:java.util.List.of(new QuotaOperationDtos.Exempt(own.line(),today,today,reason,null),new QuotaOperationDtos.Exempt(own.line(),today,today.plusDays(1),reason,null),new QuotaOperationDtos.Exempt(own.line(),today.minusDays(366),today,reason,null))){
            assertThrows(ApiException.class,()->operations.exempt(ids.newId(),request));
        }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_diaria WHERE linea_id=?",Integer.class,own.line()));
    }

    @Test void failureDuringSecondAdjustmentRollsBackEntireExemptionBatch(){
        UUID first=quota(own,today.minusDays(3)),second=quota(own,today.minusDays(2)),reason=reason(true),operation=ids.newId();
        String suffix=ids.newId().toString().replace("-","");String function="exemption_fail_"+suffix,trigger="exemption_fail_trigger_"+suffix;
        jdbc.execute("CREATE FUNCTION tuctuc."+function+"() RETURNS trigger LANGUAGE plpgsql AS $test$ BEGIN IF NEW.cuota_id='"+second+"'::uuid THEN RAISE EXCEPTION 'test exemption failure' USING ERRCODE='23514'; END IF; RETURN NEW; END;$test$");
        try{jdbc.execute("CREATE TRIGGER "+trigger+" BEFORE INSERT ON tuctuc.cuota_ajuste FOR EACH ROW EXECUTE FUNCTION tuctuc."+function+"()");
            assertThrows(DataAccessException.class,()->operations.exempt(operation,new QuotaOperationDtos.Exempt(own.line(),today.minusDays(3),today.minusDays(2),reason,"Lote atómico")));
        }finally{jdbc.execute("DROP TRIGGER IF EXISTS "+trigger+" ON tuctuc.cuota_ajuste");jdbc.execute("DROP FUNCTION tuctuc."+function+"()");}
        for(UUID quota:java.util.List.of(first,second)){assertEquals("PENDIENTE",queries.requireDto(quota).estado());assertEquals(0,queries.requireDto(quota).version());}
        assertEquals(0,receipt(operation));assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_exoneracion_lote WHERE linea_id=?",Integer.class,own.line()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_ajuste WHERE cuota_id IN (?,?)",Integer.class,first,second));
    }
}
