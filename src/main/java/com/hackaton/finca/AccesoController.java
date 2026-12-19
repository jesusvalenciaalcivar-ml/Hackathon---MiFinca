package com.hackaton.finca;

import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Entrada a la página con el enlace del bot (static/entrar.html), lista de fincas y salida. */
@RestController
class AccesoController {

  static final String COOKIE = "sesion";

  record Entrar(String codigo) {}

  record FincaPropia(String codigo, String nombre) {}

  private final AccesoServicio accesos;
  private final FincaServicio fincas;
  private final boolean https;

  AccesoController(AccesoServicio accesos, FincaServicio fincas, @Value("${app.panel-url}") String panelUrl) {
    this.accesos = accesos;
    this.fincas = fincas;
    this.https = panelUrl.strip().startsWith("https://");
  }

  /** 204: ya puede ver su página. 401: el enlace no sirve. Volver a tocar un enlace usado sirve si la sesión sigue. */
  @PostMapping("/api/entrar")
  ResponseEntity<Void> entrar(@RequestBody Entrar datos, @CookieValue(name = COOKIE, required = false) String sesion) {
    String nueva = accesos.canjear(datos.codigo()).orElse(null);
    if (nueva != null) {
      return ResponseEntity.noContent()
          .header(HttpHeaders.SET_COOKIE, cookie(nueva, AccesoServicio.DURACION_SESION)).build();
    }
    return accesos.chatDe(sesion).isPresent() ? ResponseEntity.noContent().build() : ResponseEntity.status(401).build();
  }

  @PostMapping("/api/salir")
  ResponseEntity<Void> salir(@CookieValue(name = COOKIE, required = false) String sesion) {
    accesos.cerrar(sesion);
    return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO)).build();
  }

  /** Las fincas de quien tiene la sesión abierta; sin sesión, una lista vacía. */
  @GetMapping("/api/fincas")
  List<FincaPropia> fincas(@CookieValue(name = COOKIE, required = false) String sesion) {
    return accesos.chatDe(sesion).map(fincas::propias).orElse(List.of()).stream()
        .map(f -> new FincaPropia(f.getCodigo(), f.nombreCompleto())).toList();
  }

  /** HttpOnly: ningún código de la página puede leerla. */
  private String cookie(String valor, Duration duracion) {
    return ResponseCookie.from(COOKIE, valor).httpOnly(true).secure(https).sameSite("Lax").path("/")
        .maxAge(duracion).build().toString();
  }
}
