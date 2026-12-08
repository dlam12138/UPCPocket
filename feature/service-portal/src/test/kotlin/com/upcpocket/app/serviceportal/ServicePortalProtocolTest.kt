package com.upcpocket.app.serviceportal

import org.junit.Assert.*
import org.junit.Test

class ServicePortalProtocolTest {
    @Test fun closedCatalogDoesNotBecomeEmptySuccess() {
        val error = assertThrows(ServicePortalException::class.java) { ServicePortalProtocol.catalog("{}", ServicePortalScope.PUBLIC) }
        assertEquals(ServicePortalFailure.ACCESS_DENIED, error.reason)
    }
}
