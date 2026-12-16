package com.casrusil.siierpai.modules.sso.infrastructure.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlatformCompanyControllerTest {

    @Test
    void marcaLosCorreosGratuitosComoNoCorporativos() {
        assertTrue(PlatformCompanyController.isCorporateEmail("ivan@casrusil.cl"));
        assertFalse(PlatformCompanyController.isCorporateEmail("alguien@gmail.com"));
        assertFalse(PlatformCompanyController.isCorporateEmail("Alguien@Hotmail.com"));
        assertFalse(PlatformCompanyController.isCorporateEmail(null));
    }
}
