package com.hackaton.finca;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** Un chat de Telegram: qué finca usa y en qué pregunta del registro va. */
@Entity
public class Usuario {

  public static final String CONSENTIMIENTO = "CONSENTIMIENTO";
  public static final String CEDULA = "CEDULA";
  public static final String NOMBRE = "NOMBRE";
  public static final String DUENO = "DUENO";
  public static final String HECTAREAS = "HECTAREAS";
  public static final String PRODUCTOS = "PRODUCTOS";
  /** Se le preguntó si tiene otra finca. Ya puede anotar. */
  public static final String OTRA = "OTRA";
  /** Se le preguntó qué dato está mal. Ya puede anotar. */
  public static final String CORREGIR = "CORREGIR";
  public static final String CORRIGE_PRODUCTOS = "CORRIGE_PRODUCTOS";
  public static final String LISTO = "LISTO";

  @Id
  private Long chatId;

  /** Una por persona. Nunca se muestra completa ni se envía a la IA ni a la página. */
  @Column(unique = true, length = 10)
  private String cedula;

  /** La finca que está usando. Vacío hasta que diga el nombre de la primera. */
  private String fincaCodigo;

  @Column(nullable = false)
  private String paso = CONSENTIMIENTO;

  protected Usuario() {}

  public Usuario(Long chatId) {
    this.chatId = chatId;
  }

  public Long getChatId() { return chatId; }

  public String getFincaCodigo() { return fincaCodigo; }
  public void setFincaCodigo(String fincaCodigo) { this.fincaCodigo = fincaCodigo; }

  public String getCedula() { return cedula; }
  public void setCedula(String cedula) { this.cedula = cedula; }

  public String getPaso() { return paso; }
  public void setPaso(String paso) { this.paso = paso; }
}
