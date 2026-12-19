package com.hackaton.finca;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Enlaces de un solo uso que da el bot y sesiones de la página. */
@Service
@Transactional
public class AccesoServicio {

  static final Duration DURACION_SESION = Duration.ofDays(7);

  private final AccesoRepository accesos;
  private final Duration duracionEnlace;
  private final SecureRandom azar = new SecureRandom();

  public AccesoServicio(AccesoRepository accesos, @Value("${app.enlace-minutos}") long minutos) {
    this.accesos = accesos;
    this.duracionEnlace = Duration.ofMinutes(minutos);
  }

  public long minutosEnlace() {
    return duracionEnlace.toMinutes();
  }

  public String crearEnlace(long chat) {
    accesos.borrarVencidos(Instant.now());
    return crear(chat, Acceso.ENLACE, duracionEnlace);
  }

  /** Gasta el enlace y devuelve el código de la sesión, o vacío si ya se usó, venció o no existe. */
  public Optional<String> canjear(String codigo) {
    return buscar(codigo, Acceso.ENLACE)
        .filter(a -> accesos.borrar(a.getId()) == 1)
        .map(a -> crear(a.getChatId(), Acceso.SESION, DURACION_SESION));
  }

  /** De quién es la sesión, si sigue abierta. */
  public Optional<Long> chatDe(String sesion) {
    return buscar(sesion, Acceso.SESION).map(Acceso::getChatId);
  }

  public void cerrar(String sesion) {
    buscar(sesion, Acceso.SESION).ifPresent(a -> accesos.borrar(a.getId()));
  }

  private Optional<Acceso> buscar(String codigo, String tipo) {
    return codigo == null || codigo.isEmpty() ? Optional.empty()
        : accesos.findByIdAndTipoAndVenceAfter(huella(codigo), tipo, Instant.now());
  }

  private String crear(long chat, String tipo, Duration duracion) {
    byte[] bytes = new byte[32];
    azar.nextBytes(bytes);
    String codigo = HexFormat.of().formatHex(bytes);
    accesos.save(new Acceso(huella(codigo), chat, tipo, Instant.now().plus(duracion)));
    return codigo;
  }

  private static String huella(String codigo) {
    try {
      return HexFormat.of().formatHex(
          MessageDigest.getInstance("SHA-256").digest(codigo.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e); // Todo Java trae SHA-256.
    }
  }
}
