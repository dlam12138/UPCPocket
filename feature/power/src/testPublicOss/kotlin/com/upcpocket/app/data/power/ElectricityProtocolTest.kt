package com.upcpocket.app.data.power

import org.junit.Assert.*
import org.junit.Test

class ElectricityProtocolTest {
    @Test fun closedCandidatesCannotBeAnEmptySuccess() {
        assertThrows(ElectricityProtocol.PageException::class.java) { ElectricityProtocol.parseCandidates("") }
        assertThrows(ElectricityProtocol.PageException::class.java) { ElectricityProtocol.parseForm("") }
    }
}
