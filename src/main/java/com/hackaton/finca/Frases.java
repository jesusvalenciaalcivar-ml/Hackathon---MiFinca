package com.hackaton.finca;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Pattern;

/** Convierte las anotaciones en frases como las diría una persona. Lo que va entre ⟦ ⟧ sale en negrita. */
final class Frases {

  private static final Locale ES = Locale.forLanguageTag("es");
  private static final DateTimeFormatter DIA_SEMANA = DateTimeFormatter.ofPattern("EEEE", ES);
  private static final DateTimeFormatter DIA_MES = DateTimeFormatter.ofPattern("d 'de' MMMM", ES);

  /** Productos para plantas o plagas que nunca van en un animal. "lifosato" es como suele oírse glifosato. */
  private static final Pattern VENENO_DE_PLANTAS = Pattern.compile(
      "g?lifosato|roundup|ranger|paraquat|gramoxone|2[., ]?4[ -]?d\\b|glufosinato|herbicida|mata ?(monte|maleza)|fungicida|mancozeb");

  private Frases() {}

  static String negrita(String texto) {
    return "⟦" + texto + "⟧";
  }

  /** La anotación completa, con un dato por línea. */
  static String describir(Registro r, LocalDate hoy) {
    StringBuilder t = new StringBuilder(icono(r.getEvento())).append(' ').append(negrita(titulo(r)));
    boolean cantidadEnTitulo = "COSECHA".equals(r.getEvento());
    if (r.getLabor() != null && (r.getEvento().equals("GASTO") || r.getEvento().equals("TRATAMIENTO"))) {
      t.append("\n📋 Trabajo: ").append(r.getLabor().toLowerCase(ES));
    }
    if (r.getLote() != null) {
      t.append("\n📍 ").append(mayuscula(r.getLote()));
    }
    if (r.getProblema() != null) {
      t.append("\n🦠 Problema: ").append(r.getProblema());
    }
    if (r.getPersonas() != null) {
      t.append("\n👷 ").append(r.getPersonas()).append(r.getPersonas() == 1 ? " persona" : " personas");
    }
    if (r.getProducto() != null && !cantidadEnTitulo) {
      t.append("\n🧴 Producto: ").append(r.getProducto());
    }
    if (r.getCantidad() != null && !cantidadEnTitulo) {
      t.append("\n⚖️ ").append(esDeAnimal(r.getEvento()) ? "Dosis: " : "Cantidad: ")
          .append(medida(r.getCantidad(), r.getUnidad()));
    }
    if (r.getMonto() != null && esDeAnimal(r.getEvento())) {
      t.append("\n💵 Costó ").append(plata(r.getMonto()));
    }
    if (r.getNota() != null && (r.getEvento().equals("GASTO") || r.getEvento().equals("TRATAMIENTO"))) {
      t.append("\n📝 ").append(r.getNota());
    }
    t.append("\n📅 ").append(mayuscula(cuandoFue(r.getFecha(), hoy)))
        .append(r.getMomento() == null ? "" : ", " + r.getMomento());
    if (r.getProximaFecha() != null) {
      t.append("\n⏰ Le toca otra vez ").append(cuandoToca(r.getProximaFecha(), hoy));
    }
    return t.toString();
  }

  /** Aviso si se anota un producto para plantas aplicado a un animal. No recomienda nada: solo pide revisar. */
  static String alerta(Registro r) {
    if (!esDeAnimal(r.getEvento())) {
      return "";
    }
    String dicho = FincaServicio.simple((r.getProducto() == null ? "" : r.getProducto())
        + " " + (r.getNota() == null ? "" : r.getNota()));
    return VENENO_DE_PLANTAS.matcher(dicho).find()
        ? "\n\n⚠️ " + negrita("¡Ojo!") + " Ese producto es para las plantas, no para animales. "
            + "Revisa el frasco antes de guardar. Si de verdad se lo pusiste, llama a un veterinario."
        : "";
  }

  /** Versión corta, para preguntar por algo que quedó incompleto. */
  static String resumir(GroqCliente.Anotacion a, BigDecimal monto) {
    String que = a.evento() == null ? "lo" : switch (a.evento()) {
      case "VENTA" -> "la venta";
      case "GASTO" -> "el gasto";
      case "COSECHA" -> "la cosecha";
      case "VACUNA" -> "la vacuna";
      case "PARTO" -> "el parto";
      case "TRATAMIENTO" -> "el tratamiento";
      default -> "el trabajo";
    };
    return que + (monto == null ? "" : " de " + plata(monto))
        + (a.destino() == null ? "" : " de " + lugar(a.destino()));
  }

  static String ganancia(BigDecimal n) {
    if (n.signum() == 0) {
      return "ni ganas ni pierdes";
    }
    return negrita((n.signum() < 0 ? "vas perdiendo " : "vas ganando ") + plata(n.abs()));
  }

  static String recordatorio(Registro r, LocalDate hoy) {
    String que = r.getNota() == null ? r.getEvento().toLowerCase(Locale.ROOT) : r.getNota();
    return "⏰ " + negrita("Acuérdate: " + cuandoToca(r.getProximaFecha(), hoy) + " le toca a "
        + lugar(r.getDestino())) + "\n" + mayuscula(que);
  }

  static String medida(BigDecimal cantidad, String unidad) {
    if (unidad == null) {
      return numero(cantidad);
    }
    boolean igual = cantidad.compareTo(BigDecimal.ONE) <= 0 || unidad.length() <= 2 || unidad.endsWith("s");
    String plural = igual ? unidad : unidad + (unidad.matches(".*[aeiouáéíóú]") ? "s" : "es");
    return numero(cantidad) + " " + plural;
  }

  static String plata(BigDecimal n) {
    return "$" + numero(n);
  }

  static String numero(BigDecimal n) {
    return n.signum() == 0 ? "0" : n.stripTrailingZeros().toPlainString();
  }

  static boolean esDeAnimal(String evento) {
    return "VACUNA".equals(evento) || "TRATAMIENTO".equals(evento) || "PARTO".equals(evento);
  }

  /** "Cacao" va en minúscula dentro de la frase; "Lola" no. */
  static String lugar(String destino) {
    if (destino.equals("Finca general")) {
      return "toda la finca";
    }
    return destino.matches("(Cacao|Plátano|Ganado).*")
        ? destino.substring(0, 1).toLowerCase(Locale.ROOT) + destino.substring(1) : destino;
  }

  static String mayuscula(String t) {
    return t.isEmpty() ? t : t.substring(0, 1).toUpperCase(Locale.ROOT) + t.substring(1);
  }

  /** Una línea para un botón: "17 de diciembre: Vendiste cacao por $50". */
  static String corto(Registro r) {
    return r.getFecha().format(DIA_MES) + ": " + titulo(r);
  }

  private static String titulo(Registro r) {
    String lugar = lugar(r.getDestino());
    boolean todoElGanado = r.getDestino().equals("Ganado");
    String presentacion = r.getPresentacion() == null ? "" : " " + r.getPresentacion();
    return switch (r.getEvento()) {
      case "VENTA" -> "Vendiste " + (r.getProducto() == null ? lugar : r.getProducto() + " de " + lugar) + presentacion
          + " por " + plata(r.getMonto());
      case "GASTO" -> "Gastaste " + plata(r.getMonto()) + " en " + lugar;
      case "COSECHA" -> cosecha(r, lugar + presentacion);
      case "VACUNA" -> todoElGanado ? "Vacunaste al ganado" : "Vacunaste a " + lugar;
      case "TRATAMIENTO" -> todoElGanado ? "Le diste tratamiento al ganado" : "Le diste tratamiento a " + lugar;
      case "PARTO" -> todoElGanado ? "Parió una vaca" : lugar + " parió";
      default -> r.getLabor() != null ? r.getLabor() + de(lugar)
          : "Trabajo en " + lugar + (r.getNota() == null ? "" : ": " + r.getNota());
    };
  }

  /** "Poda de cacao", "Cambio de potrero del ganado", "Limpieza en toda la finca". */
  private static String de(String lugar) {
    return lugar.equals("toda la finca") ? " en toda la finca" : lugar.equals("ganado") ? " del ganado" : " de " + lugar;
  }

  private static String cosecha(Registro r, String lugar) {
    String cuanto = medida(r.getCantidad(), r.getUnidad());
    boolean cultivo = r.getDestino().matches("(Cacao|Plátano).*");
    if (cultivo) {
      return "Cosechaste " + cuanto + " de " + lugar;
    }
    String que = r.getProducto() == null ? "" : " de " + r.getProducto();
    return "Sacaste " + cuanto + que + (r.getDestino().equals("Ganado") ? "" : " (" + lugar + ")");
  }

  private static String icono(String evento) {
    return switch (evento) {
      case "VENTA" -> "💰";
      case "GASTO" -> "💸";
      case "COSECHA" -> "🧺";
      case "VACUNA", "TRATAMIENTO" -> "💉";
      case "PARTO" -> "🐄";
      default -> "🛠️";
    };
  }

  private static String cuandoFue(LocalDate fecha, LocalDate hoy) {
    if (fecha.equals(hoy)) {
      return "hoy";
    }
    if (fecha.equals(hoy.minusDays(1))) {
      return "ayer";
    }
    return "el " + (fecha.isAfter(hoy.minusDays(7)) ? fecha.format(DIA_SEMANA) + " " : "") + fecha.format(DIA_MES);
  }

  private static String cuandoToca(LocalDate fecha, LocalDate hoy) {
    if (fecha.equals(hoy)) {
      return "hoy";
    }
    return fecha.equals(hoy.plusDays(1)) ? "mañana" : "el " + fecha.format(DIA_MES);
  }
}
