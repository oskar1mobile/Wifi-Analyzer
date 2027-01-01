package app.wifianalyzer.core

import kotlin.test.Test
import kotlin.test.assertEquals

class NetStatusTest {
    @Test fun wifi() = assertEquals(NetStatus.ONLINE, classifyNetwork(false,true,false,false,true,true))
    @Test fun vpnOverridesWifi() = assertEquals(NetStatus.VPN, classifyNetwork(true,true,false,false,true,true))
    @Test fun mobile() = assertEquals(NetStatus.MOBILE, classifyNetwork(false,false,true,false,true,true))
    @Test fun other() = assertEquals(NetStatus.OTHER, classifyNetwork(false,false,false,false,true,true))
    @Test fun portal() = assertEquals(NetStatus.LOGIN, classifyNetwork(false,true,false,true,false,true))
    @Test fun local() = assertEquals(NetStatus.LOCAL, classifyNetwork(false,true,false,false,false,false))
    @Test fun pending() = assertEquals(NetStatus.UNCONFIRMED, classifyNetwork(false,true,false,false,false,true))
}
