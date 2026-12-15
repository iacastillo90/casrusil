// A5 — reproduce la configuración de HttpClient de SiiDteStatusSoapClient (connectTimeout 15 s y
// HttpRequest SIN .timeout(...)) contra 05-sii-sin-respuesta.py. Si el SII acepta la conexión y no
// contesta, send() no vuelve nunca: aquí se corta desde afuera a los <segundos> para medirlo.
// Uso: java ClienteSiiSinTimeout.java <puerto tarpit> <segundos de observación> [timeout de request s]
import java.net.URI; import java.net.http.*; import java.time.Duration; import java.util.concurrent.*;
public class ClienteSiiSinTimeout {
  public static void main(String[] a) throws Exception {
    var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    var b = HttpRequest.newBuilder().uri(URI.create("http://127.0.0.1:" + a[0] + "/DTEWS/QueryEstUp.jws"))
        .header("Content-Type", "text/xml;charset=UTF-8").POST(HttpRequest.BodyPublishers.ofString("<x/>"));
    if (a.length > 2) b.timeout(Duration.ofSeconds(Long.parseLong(a[2])));
    var req = b.build();
    long t0 = System.nanoTime();
    var f = Executors.newSingleThreadExecutor(r -> { var t = new Thread(r); t.setDaemon(true); return t; })
        .submit(() -> client.send(req, HttpResponse.BodyHandlers.ofString()));
    try { f.get(Long.parseLong(a[1]), TimeUnit.SECONDS); System.out.println("respondió"); }
    catch (TimeoutException e) { System.out.printf("SIN RESPUESTA tras %.0f s: send() sigue bloqueado%n", (System.nanoTime() - t0) / 1e9); }
    catch (ExecutionException e) { System.out.printf("excepción tras %.1f s: %s%n", (System.nanoTime() - t0) / 1e9, e.getCause()); }
  }
}
