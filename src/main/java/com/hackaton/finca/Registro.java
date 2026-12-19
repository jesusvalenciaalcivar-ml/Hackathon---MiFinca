package com.hackaton.finca;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Una anotación del cuaderno. El panel (B) lee estos mismos nombres: no cambiarlos sin avisar. */
@Entity
public class Registro {

  public static final String PENDIENTE = "PENDIENTE";
  public static final String CONFIRMADO = "CONFIRMADO";

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false)
  private String fincaId;

  /** Chat de Telegram que la creó; vacío en los datos de ejemplo. */
  private Long chatId;

  @Column(nullable = false)
  private LocalDate fecha;

  @Column(nullable = false)
  private String destino;

  /** GASTO, VENTA, COSECHA, ACTIVIDAD, VACUNA, PARTO o TRATAMIENTO. Solo GASTO, VENTA y sanidad llevan monto. */
  @Column(nullable = false)
  private String evento;

  /** QUIMICO, ORGANICO, SANIDAD, JORNAL u OTRO. */
  private String categoria;

  private BigDecimal monto;
  private BigDecimal cantidad;
  private String unidad;

  /** Qué se aplicó o se obtuvo: "fungicida", "leche". */
  private String producto;

  /** Parte del día, si la dijo: "en la mañana". */
  private String momento;

  /** Trabajo exacto, con un nombre del catálogo Labores: "Poda", "Enfunde", "Desparasitación". */
  private String labor;

  /** Cómo estaba lo cosechado o vendido: "en baba", "seco", "de rechazo". Cambia mucho el precio. */
  private String presentacion;

  /** Plaga o enfermedad: "monilia", "sigatoka", "mastitis". */
  private String problema;

  /** Parte de la finca: "lote 2", "potrero 1". */
  private String lote;

  /** Cuánta gente trabajó. */
  private Integer personas;

  @Column(length = 500)
  private String nota;

  private LocalDate proximaFecha;

  /** PENDIENTE hasta que el agricultor confirma. */
  @Column(nullable = false)
  private String estado = PENDIENTE;

  /** Si es una corrección sin confirmar, la anotación que va a reemplazar. */
  private Long reemplazaA;

  public Long getId() { return id; }

  public Long getReemplazaA() { return reemplazaA; }
  public void setReemplazaA(Long reemplazaA) { this.reemplazaA = reemplazaA; }

  public String getFincaId() { return fincaId; }
  public void setFincaId(String fincaId) { this.fincaId = fincaId; }

  public Long getChatId() { return chatId; }
  public void setChatId(Long chatId) { this.chatId = chatId; }

  public LocalDate getFecha() { return fecha; }
  public void setFecha(LocalDate fecha) { this.fecha = fecha; }

  public String getDestino() { return destino; }
  public void setDestino(String destino) { this.destino = destino; }

  public String getEvento() { return evento; }
  public void setEvento(String evento) { this.evento = evento; }

  public String getCategoria() { return categoria; }
  public void setCategoria(String categoria) { this.categoria = categoria; }

  public BigDecimal getMonto() { return monto; }
  public void setMonto(BigDecimal monto) { this.monto = monto; }

  public BigDecimal getCantidad() { return cantidad; }
  public void setCantidad(BigDecimal cantidad) { this.cantidad = cantidad; }

  public String getUnidad() { return unidad; }
  public void setUnidad(String unidad) { this.unidad = unidad; }

  public String getProducto() { return producto; }
  public void setProducto(String producto) { this.producto = producto; }

  public String getMomento() { return momento; }
  public void setMomento(String momento) { this.momento = momento; }

  public String getLabor() { return labor; }
  public void setLabor(String labor) { this.labor = labor; }

  public String getPresentacion() { return presentacion; }
  public void setPresentacion(String presentacion) { this.presentacion = presentacion; }

  public String getProblema() { return problema; }
  public void setProblema(String problema) { this.problema = problema; }

  public String getLote() { return lote; }
  public void setLote(String lote) { this.lote = lote; }

  public Integer getPersonas() { return personas; }
  public void setPersonas(Integer personas) { this.personas = personas; }

  public String getNota() { return nota; }
  public void setNota(String nota) { this.nota = nota; }

  public LocalDate getProximaFecha() { return proximaFecha; }
  public void setProximaFecha(LocalDate proximaFecha) { this.proximaFecha = proximaFecha; }

  public String getEstado() { return estado; }
  public void setEstado(String estado) { this.estado = estado; }
}
