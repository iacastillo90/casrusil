// A5 — aplica las migraciones Flyway de una carpeta a una base, con la misma configuración que
// application.properties (baseline-on-migrate=true, baseline-version=1).
// Uso: java -cp "<BOOT-INF/lib>/*" Migrar.java <jdbcUrl> <usuario> <clave> <carpeta de migraciones> [versión objetivo]
import org.flywaydb.core.Flyway;
public class Migrar {
  public static void main(String[] a) {
    var f = Flyway.configure().dataSource(a[0], a[1], a[2]).locations("filesystem:" + a[3])
        .baselineOnMigrate(true).baselineVersion("1").target(a.length > 4 ? a[4] : "latest").load();
    try {
      var r = f.migrate();
      System.out.println("OK: " + r.migrationsExecuted + " migraciones, versión final " + r.targetSchemaVersion);
    } catch (Exception e) {
      System.out.println("FALLA: " + e.getMessage().lines().limit(6).reduce("", (x, y) -> x + "\n  " + y));
      System.exit(1);
    }
  }
}
