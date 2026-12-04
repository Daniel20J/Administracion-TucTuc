package com.tuctuc.common;

import com.tuctuc.common.ids.UuidGenerator;
import java.util.HashSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UuidGeneratorTest {
    @Test void producesDistinctRfc9562VersionSevenIdentifiers() {
        var generator = new UuidGenerator();
        var ids = new HashSet<UUID>();
        for (int i = 0; i < 10_000; i++) {
            var id = generator.newId();
            assertEquals(7, id.version());
            assertEquals(2, id.variant());
            assertTrue(ids.add(id));
        }
    }
}
