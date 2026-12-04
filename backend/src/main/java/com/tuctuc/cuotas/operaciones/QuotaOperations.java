package com.tuctuc.cuotas.operaciones;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.audit.AuditWriter;
import com.tuctuc.common.ids.UuidGenerator;
import com.tuctuc.common.idempotency.IdempotencyService;
import com.tuctuc.common.money.Amounts;
import com.tuctuc.common.security.AccessActor;
import com.tuctuc.cuotas.QuotaDto;
import com.tuctuc.cuotas.QuotaScope;
import com.tuctuc.cuotas.consulta.QuotaQueries;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuotaOperations {
    private final QuotaLedgerRepository ledger;
    private final QuotaScope scope;
    private final QuotaQueries quotas;
    private final PaymentQueries payments;
    private final IdempotencyService receipts;
    private final AuditWriter audit;
    private final UuidGenerator ids;
    private final Clock clock;
    public QuotaOperations(QuotaLedgerRepository ledger,QuotaScope scope,QuotaQueries quotas,PaymentQueries payments,
                           IdempotencyService receipts,AuditWriter audit,UuidGenerator ids,Clock clock) {
        this.ledger=ledger;this.scope=scope;this.quotas=quotas;this.payments=payments;this.receipts=receipts;this.audit=audit;this.ids=ids;this.clock=clock;
    }

    @Transactional(readOnly=true)
    public QuotaOperationDtos.Preview simulate(QuotaOperationDtos.Payment request) {
        var actor=scope.requireWriter();scope.requireLine(request.lineaId(),actor);validatePayment(request);
        belong(request.lineaId(),request.pilotoId());
        return preview(plan(request.lineaId(),request.pilotoId(),request.fechaPago(),Amounts.parsePositive(request.monto()),request.modoAplicacion(),request.cuotasSeleccionadas(),false),Amounts.parsePositive(request.monto()));
    }
    @Transactional
    public PaymentDto pay(UUID operation,QuotaOperationDtos.Payment request) {
        var actor=scope.requireWriter();scope.requireLine(request.lineaId(),actor);validatePaymentShape(request);
        UUID id=receipts.execute(actor.userId(),operation,"POST:/cuotas/pagos",request,()->{
            lock(actor,request.lineaId());validatePayment(request);belong(request.lineaId(),request.pilotoId());
            var amount=Amounts.parsePositive(request.monto());var plan=plan(request.lineaId(),request.pilotoId(),request.fechaPago(),amount,request.modoAplicacion(),request.cuotasSeleccionadas(),true);
            UUID created=ids.newId();ledger.insertPayment(created,request,actor.userId(),amount.subtract(total(plan)));
            apply(plan,created,"PAGO",actor,request.fechaPago(),operation,request.observacion());
            audit.record(actor.userId(),"pago_cuota",created,"QUOTA_PAYMENT_RECEIVED",0L);return created;
        });
        lock(actor,request.lineaId());scope.requirePayment(id,actor);return payments.requireDto(id);
    }
    @Transactional
    public PaymentDto advance(UUID id,UUID operation,QuotaOperationDtos.Advance request) {
        var actor=scope.requireWriter();scope.requirePayment(id,actor);validateSelection(request.modoAplicacion(),request.cuotasSeleccionadas());Amounts.parsePositive(request.monto());version(request.version());observation(request.observacion());
        UUID result=receipts.execute(actor.userId(),operation,"POST:/cuotas/pagos/"+id+"/aplicar-anticipo",request,()->{
            var before=ledger.payment(id,false).orElseThrow(QuotaOperations::missing);lock(actor,before.line());scope.requirePayment(id,actor);
            var source=ledger.payment(id,true).orElseThrow(QuotaOperations::missing);confirmed(source,request.version());
            var amount=Amounts.parsePositive(request.monto());if(amount.compareTo(source.available())>0)throw semantic("El importe supera el anticipo disponible");
            var plan=plan(source.line(),source.pilot(),today(),amount,request.modoAplicacion(),request.cuotasSeleccionadas(),true);
            if(total(plan).compareTo(amount)!=0)throw semantic("No existe deuda seleccionada suficiente para aplicar todo el importe");
            ledger.useAdvance(id,source.available().subtract(amount),source.version());apply(plan,id,"ANTICIPO",actor,today(),operation,request.observacion());
            audit.record(actor.userId(),"pago_cuota",id,"ADVANCE_EXPLICITLY_APPLIED",source.version()+1);return id;
        });
        revalidate(actor);scope.requirePayment(result,actor);return payments.requireDto(result);
    }
    @Transactional
    public PaymentDto reverse(UUID id,UUID operation,QuotaOperationDtos.Reverse request) {
        var actor=scope.requireWriter();scope.requirePayment(id,actor);version(request.version());
        if(request.motivo()==null||request.motivo().isBlank()||request.motivo().length()>1000)throw invalid("Indica el motivo de reversión");
        UUID result=receipts.execute(actor.userId(),operation,"POST:/cuotas/pagos/"+id+"/revertir",request,()->{
            var before=ledger.payment(id,false).orElseThrow(QuotaOperations::missing);lock(actor,before.line());scope.requirePayment(id,actor);
            var source=ledger.payment(id,true).orElseThrow(QuotaOperations::missing);confirmed(source,request.version());
            var affected=ledger.paymentQuotas(id);for(UUID quota:affected)ledger.quota(quota,true).orElseThrow(QuotaOperations::missing);
            ledger.reverse(id,actor.userId(),request.motivo(),clock.instant());
            for(UUID quota:affected){ledger.recompute(quota);audit.record(actor.userId(),"cuota_diaria",quota,"PAYMENT_REVERSED_FROM_QUOTA",null);}
            audit.record(actor.userId(),"pago_cuota",id,"QUOTA_PAYMENT_REVERSED",source.version()+1);return id;
        });
        revalidate(actor);scope.requirePayment(result,actor);return payments.requireDto(result);
    }
    @Transactional
    public QuotaOperationDtos.Exemption exempt(UUID operation,QuotaOperationDtos.Exempt request) {
        var actor=scope.requireWriter();scope.requireLine(request.lineaId(),actor);observation(request.observacion());
        UUID id=receipts.execute(actor.userId(),operation,"POST:/cuotas/exonerar",request,()->{
            lock(actor,request.lineaId());
            if(request.desde()==null||request.hasta()==null||request.hasta().isBefore(request.desde())||request.hasta().isAfter(today())||ChronoUnit.DAYS.between(request.desde(),request.hasta())>365)throw invalid("Selecciona un rango de hasta 366 días transcurridos");
            var reason=reason(request.motivoId(),true);var rows=ledger.range(request.lineaId(),request.desde(),request.hasta());if(rows.isEmpty())throw semantic("El rango no contiene cuotas generadas");
            for(var row:rows)adjustable(row);
            UUID batch=ids.newId();ledger.insertBatch(batch,request,reason,actor.userId());
            for(var row:rows){ledger.adjust(row,Amounts.ZERO,reason,request.observacion(),actor.userId(),operation,ids.newId(),batch);audit.record(actor.userId(),"cuota_diaria",row.id(),"QUOTA_EXEMPTED",row.version()+1);}
            audit.record(actor.userId(),"cuota_exoneracion_lote",batch,"QUOTA_EXEMPTION_BATCH",0L);return batch;
        });
        revalidate(actor);return exemption(id);
    }
    @Transactional(readOnly=true)
    public QuotaOperationDtos.Exemption exemption(UUID id) {
        var actor=scope.requireWriter();var batch=ledger.batch(id).orElseThrow(QuotaOperations::missing);scope.requireLine(batch.line(),actor);
        return new QuotaOperationDtos.Exemption(id,batch.line(),batch.from(),batch.until(),quotas.exemptionBatch(id));
    }
    @Transactional
    public QuotaDto annotate(UUID id,UUID operation,QuotaOperationDtos.Annotate request) {
        var actor=scope.requireWriter();scope.requireQuota(id,actor);version(request.version());observation(request.observacion());
        UUID result=receipts.execute(actor.userId(),operation,"PATCH:/cuotas/"+id,request,()->{
            var before=ledger.quota(id,false).orElseThrow(QuotaOperations::missing);lock(actor,before.line());scope.requireQuota(id,actor);
            var row=ledger.quota(id,true).orElseThrow(QuotaOperations::missing);checkVersion(row.version(),request.version());
            if(!List.of("PENDIENTE","PARCIAL").contains(row.state()))throw semantic("Sólo se puede anotar una cuota pendiente o parcial");
            var reason=reason(request.motivoId(),false);ledger.annotate(id,reason,request.observacion());
            audit.record(actor.userId(),"cuota_diaria",id,"NON_DELIVERY_NOTED",row.version()+1);return id;
        });
        revalidate(actor);return quotas.requireDto(result);
    }
    @Transactional
    public QuotaDto adjust(UUID id,UUID operation,QuotaOperationDtos.Adjust request) {
        var actor=scope.requireWriter();scope.requireQuota(id,actor);version(request.version());Amounts.parseNonNegative(request.montoExigible());observation(request.observacion());
        UUID result=receipts.execute(actor.userId(),operation,"POST:/cuotas/"+id+"/ajustar-monto",request,()->{
            var before=ledger.quota(id,false).orElseThrow(QuotaOperations::missing);lock(actor,before.line());scope.requireQuota(id,actor);
            var row=ledger.quota(id,true).orElseThrow(QuotaOperations::missing);checkVersion(row.version(),request.version());adjustable(row);
            var due=Amounts.parseNonNegative(request.montoExigible());if(due.compareTo(row.expected())>0)throw semantic("El monto exigible no puede superar el monto original");
            var reason=reason(request.motivoId(),true);
            if(due.compareTo(row.due())!=0){ledger.adjust(row,due,reason,request.observacion(),actor.userId(),operation,ids.newId(),null);audit.record(actor.userId(),"cuota_diaria",id,"QUOTA_COLLECTIBLE_ADJUSTED",row.version()+1);}
            return id;
        });
        revalidate(actor);return quotas.requireDto(result);
    }
    private void validatePaymentShape(QuotaOperationDtos.Payment request) {
        if(request.lineaId()==null||request.pilotoId()==null||request.fechaPago()==null||request.metodo()==null||!List.of("EFECTIVO","TRANSFERENCIA").contains(request.metodo()))throw invalid("Verifica el contexto, fecha y método del pago");
        Amounts.parsePositive(request.monto());validateSelection(request.modoAplicacion(),request.cuotasSeleccionadas());observation(request.observacion());
    }
    private void validatePayment(QuotaOperationDtos.Payment request){validatePaymentShape(request);if(request.fechaPago().isAfter(today()))throw invalid("La fecha real del pago no puede ser futura");}
    private void validateSelection(String mode,List<UUID> selected) {
        if(selected==null||selected.size()>1000||selected.stream().anyMatch(Objects::isNull)||new HashSet<>(selected).size()!=selected.size()
                || !("ANTIGUEDAD".equals(mode)&&selected.isEmpty()||"SELECCION".equals(mode)&&!selected.isEmpty()))throw invalid("Selecciona antigüedad sin días o una selección única de cuotas");
    }
    private List<Allocation> plan(UUID line,UUID pilot,LocalDate date,BigDecimal amount,String mode,List<UUID> selected,boolean lock) {
        var rows=ledger.debt(line,pilot,date,"SELECCION".equals(mode)?selected:null,lock);
        if("SELECCION".equals(mode)&&rows.size()!=selected.size())throw semantic("La selección debe contener cuotas pendientes del mismo piloto y línea, no posteriores al pago; conserva un anticipo para aplicarlo después");
        var result=new ArrayList<Allocation>();var remainder=amount;
        for(var row:rows){if(remainder.signum()==0)break;var apply=remainder.min(row.balance());result.add(new Allocation(row,apply));remainder=remainder.subtract(apply);}
        return result;
    }
    private record Allocation(QuotaLedgerRepository.Quota quota,BigDecimal amount){ }
    private static BigDecimal total(List<Allocation> allocations){return allocations.stream().map(Allocation::amount).reduce(Amounts.ZERO,BigDecimal::add);}
    private static QuotaOperationDtos.Preview preview(List<Allocation> allocations,BigDecimal amount) {
        var items=allocations.stream().map(a->{var left=a.quota().balance().subtract(a.amount());return new QuotaOperationDtos.PreviewApplication(a.quota().id(),a.quota().date(),Amounts.format(a.amount()),Amounts.format(left),left.signum()==0?"ENTREGADA":"PARCIAL");}).toList();
        return new QuotaOperationDtos.Preview(Amounts.format(amount),Amounts.format(total(allocations)),Amounts.format(amount.subtract(total(allocations))),items);
    }
    private void apply(List<Allocation> allocations,UUID payment,String origin,AccessActor actor,LocalDate date,UUID operation,String observation) {
        for(var a:allocations){ledger.insertApplication(ids.newId(),payment,a.quota().id(),a.amount(),origin,actor.userId(),clock.instant(),date,operation,observation);ledger.recompute(a.quota().id());audit.record(actor.userId(),"cuota_diaria",a.quota().id(),"QUOTA_PAYMENT_APPLIED",a.quota().version()+1);}
    }
    private void lock(AccessActor actor,UUID line){revalidate(actor);scope.requireLine(line,actor);ledger.lockLine(line);}
    private void revalidate(AccessActor actor){ledger.lockFleet();scope.revalidateActor(actor);}
    private void belong(UUID line,UUID pilot){if(!ledger.pilotBelongs(line,pilot))throw semantic("El piloto no tiene asignación ni obligaciones en esta línea");}
    private QuotaLedgerRepository.Reason reason(UUID id,boolean exempts){var reason=ledger.reason(id);if(reason==null||!reason.active()||reason.exempts()!=exempts)throw semantic(exempts?"Selecciona un motivo activo que exonere":"Selecciona un motivo activo de no entrega sin exoneración");return reason;}
    private static void adjustable(QuotaLedgerRepository.Quota row){if(row.state().equals("EXONERADA"))throw semantic("La cuota ya está exonerada");if(row.paid().signum()>0)throw semantic("Revierte explícitamente los pagos aplicados antes de exonerar o ajustar");}
    private static void confirmed(QuotaLedgerRepository.PaymentRow source,Long version){checkVersion(source.version(),version);if(!"CONFIRMADO".equals(source.state()))throw semantic("El pago ya está revertido");}
    private static void version(Long version){if(version==null||version<0)throw invalid("Se requiere una versión válida");}
    private static void checkVersion(long current,Long supplied){if(supplied==null||current!=supplied)throw new ApiException(HttpStatus.CONFLICT,"VERSION_CONFLICT","El registro cambió; consulta su versión actual");}
    private static void observation(String value){if(value!=null&&value.length()>2000)throw invalid("La observación supera 2000 caracteres");}
    private LocalDate today(){return LocalDate.now(clock.withZone(ZoneId.of("America/Guatemala")));}
    private static ApiException invalid(String text){return new ApiException(HttpStatus.BAD_REQUEST,"VALIDATION_ERROR",text);}
    private static ApiException semantic(String text){return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,"QUOTA_OPERATION_NOT_ALLOWED",text);}
    private static ApiException missing(){return new ApiException(HttpStatus.NOT_FOUND,"RESOURCE_NOT_FOUND","Registro no encontrado");}
}
