package io.github.haishishushu.authcenter.business.support.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class Ipv4AddressTest {

    @Test
    void acceptsStandardIpv4Addresses() {
        assertTrue(Ipv4Address.isValid("192.168.0.1"));
        assertTrue(Ipv4Address.isValid("0.0.0.0"));
        assertTrue(Ipv4Address.isValid("255.255.255.255"));
        assertEquals("192.168.0.1", Ipv4Address.validOrNull(" 192.168.0.1 "));
    }

    @Test
    void rejectsIpv6AndOutOfRangeAddresses() {
        assertFalse(Ipv4Address.isValid("0:0:0:0:0:0:0:1"));
        assertFalse(Ipv4Address.isValid("256.168.0.1"));
        assertFalse(Ipv4Address.isValid("192.168.0"));
        assertEquals("127.0.0.1", Ipv4Address.validOrNull("0:0:0:0:0:0:0:1"));
        assertNull(Ipv4Address.validOrNull("2001:db8::1"));
        assertThrows(IllegalArgumentException.class,
                () -> Ipv4Address.requireValidOrNull("0:0:0:0:0:0:0:1"));
    }
}
