package com.casrusil.siierpai.modules.sso.security;

import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.infrastructure.security.JwtTokenProvider;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtTokenProviderTest {

    // Valor solo de prueba, armado en tiempo de ejecución para no dejar un literal con forma de secreto.
    private static final String SECRET = "solo-para-tests-".repeat(3);

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { "corto", "defaultSuperSecretKey123!",
            "__GENERAR_CON_openssl_rand_hex_64__xxxxxxxxxxxxxxxxxxxx",
            "defaultSecretKeyMustBeLongEnoughToBeSecureAndAtLeast256Bits" })
    void rechazaSecretosAusentesCortosODeEjemplo(String secret) {
        assertThrows(IllegalStateException.class, () -> new JwtTokenProvider(secret, 3_600_000));
    }

    @Test
    void elTokenSobreviveAUnReinicioConElMismoSecreto() {
        CompanyId company = CompanyId.random();
        String token = new JwtTokenProvider(SECRET, 3_600_000).generateToken(UserId.random(), company, UserRole.ADMIN);

        // Otra instancia (reinicio o segunda réplica) con el mismo secreto acepta el token.
        JwtTokenProvider otraInstancia = new JwtTokenProvider(SECRET, 3_600_000);
        assertTrue(otraInstancia.validateToken(token));
        assertEquals(company, otraInstancia.getCompanyIdFromToken(token));
    }

    @Test
    void unTokenFirmadoConOtroSecretoNoEsValido() {
        String token = new JwtTokenProvider(SECRET, 3_600_000)
                .generateToken(UserId.random(), CompanyId.random(), UserRole.USER);

        assertFalse(new JwtTokenProvider("otro-secreto-de-tests-".repeat(3), 3_600_000).validateToken(token));
    }
}
