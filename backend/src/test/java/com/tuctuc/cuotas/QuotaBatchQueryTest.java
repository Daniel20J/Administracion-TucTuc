package com.tuctuc.cuotas;

import com.tuctuc.common.security.AccessActor;
import com.tuctuc.common.security.Role;
import com.tuctuc.cuotas.consulta.QuotaQueries;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class QuotaBatchQueryTest {
    @Test void aLargeBatchUsesOneParameterizedAuthorizedQueryInsteadOfReadingEachQuota(){
        JdbcTemplate jdbc=mock(JdbcTemplate.class);QuotaScope scope=mock(QuotaScope.class);
        UUID owner=UUID.randomUUID(),batch=UUID.randomUUID();
        var actor=new AccessActor(owner,UUID.randomUUID(),Role.PROPIETARIO);
        when(scope.requireWriter()).thenReturn(actor);
        when(scope.quotaClause(eq(actor),anyList(),eq("q"),eq("l"))).thenAnswer(invocation->{
            List<Object> arguments=invocation.getArgument(1);arguments.add(owner);return "l.propietario_id=?";
        });
        List<QuotaDto> rows=java.util.Collections.nCopies(366,mock(QuotaDto.class));
        when(jdbc.query(anyString(),org.mockito.ArgumentMatchers.<RowMapper<QuotaDto>>any(),any(Object[].class))).thenReturn(rows);
        var result=new QuotaQueries(jdbc,scope,Clock.systemUTC()).exemptionBatch(batch);
        assertSame(rows,result);
        ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> arguments=ArgumentCaptor.forClass(Object[].class);
        verify(jdbc,times(1)).query(sql.capture(),org.mockito.ArgumentMatchers.<RowMapper<QuotaDto>>any(),arguments.capture());
        assertArrayEquals(new Object[]{owner,batch},arguments.getValue());
        assertTrue(sql.getValue().contains("WHERE l.propietario_id=? AND batch.id=? ORDER BY q.fecha,q.id"));
        assertTrue(sql.getValue().contains("batch.id=q.exoneracion_lote_id AND batch.linea_id=q.linea_id"));
        verifyNoMoreInteractions(jdbc);
    }
}
