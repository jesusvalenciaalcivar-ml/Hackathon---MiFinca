package com.hackaton.finca;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.LocalDate;

/** Mensaje recibido que todavía no se procesa. Vive en la base para no perderse si algo falla. */
@Entity
public class Entrada {

  /** Número que da Telegram: si el mismo mensaje llega dos veces, no se duplica. */
  @Id
  private Long id;

  @Column(nullable = false)
  private Long chatId;

  /** Día en que Telegram recibió el mensaje, aunque se procese después. */
  @Column(nullable = false)
  private LocalDate fecha;

  @Column(length = 4096)
  private String texto;

  /** El audio queda guardado en Telegram; con este código se puede descargar después. */
  private String vozId;

  /** Número del mensaje en el chat, para poder borrar el que trae la cédula. */
  private Long mensajeId;

  private int intentos;
  private boolean avisado;

  protected Entrada() {}

  public Entrada(Long id, Long chatId, LocalDate fecha, String texto, String vozId, Long mensajeId) {
    this.id = id;
    this.chatId = chatId;
    this.fecha = fecha;
    this.texto = texto;
    this.vozId = vozId;
    this.mensajeId = mensajeId;
  }

  public Long getId() { return id; }
  public Long getChatId() { return chatId; }
  public LocalDate getFecha() { return fecha; }
  public String getTexto() { return texto; }
  public Long getMensajeId() { return mensajeId; }
  public String getVozId() { return vozId; }

  public int getIntentos() { return intentos; }
  public void setIntentos(int intentos) { this.intentos = intentos; }

  public boolean isAvisado() { return avisado; }
  public void setAvisado(boolean avisado) { this.avisado = avisado; }
}
