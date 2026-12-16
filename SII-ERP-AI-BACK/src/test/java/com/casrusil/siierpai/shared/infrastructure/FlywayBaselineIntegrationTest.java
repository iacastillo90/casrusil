package com.casrusil.siierpai.shared.infrastructure;

import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Línea base de Flyway sobre una base que ya existía sin historial (como la del VPS, creada a
 * partir de schema.sql y con datos). Flyway marca la versión 0, corre el V1 sin romper nada
 * porque es idempotente, y una segunda pasada no hace nada.
 */
class FlywayBaselineIntegrationTest extends BaseIntegrationTest {

    private static final String LEGACY_DB = "base_existente";

    @Test
    void unaBaseExistenteSinHistorialSeMarcaEnCeroYQuedaAlDia() throws Exception {
        try (Connection admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()); Statement st = admin.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS " + LEGACY_DB);
            st.execute("CREATE DATABASE " + LEGACY_DB);
        }
        String url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/" + LEGACY_DB);
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                POSTGRES.getPassword());

        // La base "de producción": el esquema aplicado a mano y una empresa con datos, sin Flyway.
        try (Connection c = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(c, new ClassPathResource("db/migration/V1__esquema_base.sql"));
            try (Statement st = c.createStatement()) {
                st.execute("ALTER TABLE public.pay_employees DROP COLUMN IF EXISTS user_id");
                st.execute("CREATE TABLE IF NOT EXISTS public.dato_previo (id int PRIMARY KEY)");
                st.execute("INSERT INTO public.dato_previo VALUES (1)");
            }
        }

        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load();
        MigrateResult first = flyway.migrate();
        assertThat(first.success).isTrue();
        assertThat(first.migrationsExecuted).isGreaterThanOrEqualTo(1);
        assertThat(Arrays.stream(flyway.info().applied()).map(MigrationInfo::getVersion).map(Object::toString))
                .contains("0", "1");

        // Lo que faltaba (la columna de una fase posterior) quedó creado y los datos siguen ahí.
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            ResultSet column = st.executeQuery("SELECT 1 FROM information_schema.columns "
                    + "WHERE table_name = 'pay_employees' AND column_name = 'user_id'");
            assertThat(column.next()).isTrue();
            ResultSet data = st.executeQuery("SELECT count(*) FROM public.dato_previo");
            data.next();
            assertThat(data.getInt(1)).isEqualTo(1);
        }

        // Una segunda pasada no hace nada.
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
    }
}
