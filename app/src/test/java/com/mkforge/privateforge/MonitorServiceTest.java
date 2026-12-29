package com.mkforge.privateforge;

import android.net.wifi.WifiManager;
import org.junit.Test;
import java.util.Collections;
import java.util.Set;
import static org.junit.Assert.*;

public class MonitorServiceTest {

    private final Set<String> excluded = Collections.singleton("Work");

    @Test
    public void turnsOffOnExcludedWifi() {
        assertEquals(Boolean.FALSE, MonitorService.resolvePrivateDNS("\"Work\"", true, excluded));
    }

    @Test
    public void turnsOnOnOtherWifi() {
        assertEquals(Boolean.TRUE, MonitorService.resolvePrivateDNS("\"Home\"", true, excluded));
    }

    @Test
    public void turnsOnOnMobileData() {
        assertEquals(Boolean.TRUE, MonitorService.resolvePrivateDNS(null, false, excluded));
    }

    @Test
    public void handlesMissingLocation() {
        Boolean expected = Boolean.TRUE;
        assertEquals(expected,
            MonitorService.resolvePrivateDNS(WifiManager.UNKNOWN_SSID, true, excluded));
        assertEquals(expected,
            MonitorService.resolvePrivateDNS(null, true, excluded));
    }

    @Test
    public void turnsOnWhenExcludedListEmpty() {
        assertEquals(Boolean.TRUE,
            MonitorService.resolvePrivateDNS("\"Work\"", true, Collections.emptySet()));
    }

    @Test
    public void stripsQuotesFromSSID() {
        assertEquals(Boolean.FALSE,
            MonitorService.resolvePrivateDNS("Work", true, excluded));
        assertEquals(Boolean.FALSE,
            MonitorService.resolvePrivateDNS("\"Work\"", true, excluded));
    }

    @Test
    public void handlesRawSSIDNullOnWifi() {
        Boolean expected = Boolean.TRUE;
        assertEquals(expected,
            MonitorService.resolvePrivateDNS(null, true, Collections.emptySet()));
    }
}