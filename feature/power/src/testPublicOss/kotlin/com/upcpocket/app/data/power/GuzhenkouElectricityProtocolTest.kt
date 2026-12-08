package com.upcpocket.app.data.power

import org.junit.Assert.*
import org.junit.Test

class GuzhenkouElectricityProtocolTest {
    @Test fun closedProtocolRejectsRequestsAndResponses() {
        assertThrows(GuzhenkouElectricityProtocol.ProtocolException::class.java) { GuzhenkouElectricityProtocol.buildingsRequestBody() }
        assertThrows(GuzhenkouElectricityProtocol.ProtocolException::class.java) { GuzhenkouElectricityProtocol.parseBuildings("{}") }
    }
}
