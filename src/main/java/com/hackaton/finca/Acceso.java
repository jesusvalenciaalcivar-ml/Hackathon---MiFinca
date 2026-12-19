package com.hackaton.finca;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.Instant;

/** Permiso para ver la página: un enlace de un solo uso o la sesión que queda abierta en el celular. */
@Entity
public class Acceso {

  public static final String ENLACE = "ENLACE";
  public static final String SESION = "SESION";

  /** Huella SHA-256 del código. El código real nunca se guarda: quien lea la base no puede entrar con esto. */
  @Id
  private String id;

  @Column(nullable = false)
  private Long chatId;

  @Column(nullable = false)
  private String tipo;

  @Column(nullable = false)
  private Instant vence;

  protected Acceso() {}

  public Acceso(String id, Long chatId, String tipo, Instant vence) {
    this.id = id;
    this.chatId = chatId;
    this.tipo = tipo;
    this.vence = vence;
  }

  public String getId() { return id; }
  public Long getChatId() { return chatId; }
  public String getTipo() { return tipo; }
  public Instant getVence() { return vence; }
}
