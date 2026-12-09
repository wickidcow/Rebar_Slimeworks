package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;
import java.util.HashSet;
import static org.junit.jupiter.api.Assertions.*;

class MetalResourceTest {
    @Test void exactNineDustTypesInOwnerModelNamespace() {
        assertEquals(9, MetalResource.values().length);
        var ids = new HashSet<String>();
        var ingots = new HashSet<String>();
        for (MetalResource value : MetalResource.values()) {
            assertTrue(ids.add(value.dustKey()), "Duplicate dust ID");
            assertTrue(ingots.add(value.ingotKey()), "Duplicate ingot ID");
            assertSame(value, MetalResource.fromDustId(value.dustKey()));
            assertTrue(value.dustKey().startsWith("slimeworks:"));
            assertFalse(value.dustBase().isBlank());
            assertFalse(value.ingotBase().isBlank());
        }
        assertEquals("slimeworks:lead_dust", MetalResource.LEAD.dustKey());
        assertEquals("slimeworks:lead_ingot", MetalResource.LEAD.ingotKey());
        assertEquals("slimeworks:gold_4k", MetalResource.GOLD.ingotKey());
        assertEquals("minecraft:iron_ingot", MetalResource.IRON.ingotKey());
        assertFalse(MetalResource.IRON.usesNativeIngot());
        assertTrue(MetalResource.LEAD.usesNativeIngot());
    }

    @Test void allNineUniformRollBoundariesAreStable() {
        var seen = new HashSet<MetalResource>();
        for (int i = 0; i < 9; i++) {
            MetalResource dust = MetalResource.fromRoll(i);
            assertEquals(MetalResource.values()[i], dust);
            seen.add(dust);
        }
        assertEquals(9, seen.size());
        assertThrows(IllegalArgumentException.class, () -> MetalResource.fromRoll(-1));
        assertThrows(IllegalArgumentException.class, () -> MetalResource.fromRoll(9));
    }
}
