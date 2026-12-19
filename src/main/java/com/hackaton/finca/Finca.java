package com.hackaton.finca;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Datos de la finca. El código es el mismo que Registro.fincaId y que el enlace del panel. */
@Entity
public class Finca {

  @Id
  private String codigo;

  /** Chat de quien la registró; vacío en la finca de la demo. */
  private Long chatId;

  @Column(nullable = false)
  private String nombre;

  private String dueno;
  private BigDecimal hectareas;

  private boolean platano;
  private boolean cacao;
  private boolean ganado;

  protected Finca() {}

  public Finca(String codigo, Long chatId, String nombre) {
    this.codigo = codigo;
    this.chatId = chatId;
    this.nombre = nombre;
  }

  /** Lo que produce, para mostrar: una, dos o las tres cosas. */
  public List<String> getProductos() {
    List<String> lista = new ArrayList<>();
    if (platano) {
      lista.add("Plátano");
    }
    if (cacao) {
      lista.add("Cacao");
    }
    if (ganado) {
      lista.add("Ganado");
    }
    return lista;
  }

  /** A qué se le puede anotar algo, sin contar los animales con nombre. */
  public List<String> destinos() {
    List<String> lista = getProductos();
    lista.add("Finca general");
    return lista;
  }

  /** Fila en la que se suma un destino: los animales con nombre van en Ganado, y "platano " en Plátano. */
  public String grupo(String destino) {
    String d = FincaServicio.simple(destino);
    if (d.startsWith("cacao")) {
      return "Cacao";
    }
    if (d.startsWith("platano")) {
      return "Plátano";
    }
    return ganado && !d.equals("finca general") ? "Ganado" : destino.strip();
  }

  /** "Finca La Esperanza", sin repetir la palabra si ya la dijo. */
  public String nombreCompleto() {
    return FincaServicio.simple(nombre).startsWith("finca ") ? nombre : "Finca " + nombre;
  }

  public String getCodigo() { return codigo; }
  public Long getChatId() { return chatId; }

  public String getNombre() { return nombre; }
  public void setNombre(String nombre) { this.nombre = nombre; }

  public String getDueno() { return dueno; }
  public void setDueno(String dueno) { this.dueno = dueno; }

  public BigDecimal getHectareas() { return hectareas; }
  public void setHectareas(BigDecimal hectareas) { this.hectareas = hectareas; }

  public boolean isPlatano() { return platano; }
  public void setPlatano(boolean platano) { this.platano = platano; }

  public boolean isCacao() { return cacao; }
  public void setCacao(boolean cacao) { this.cacao = cacao; }

  public boolean isGanado() { return ganado; }
  public void setGanado(boolean ganado) { this.ganado = ganado; }
}
