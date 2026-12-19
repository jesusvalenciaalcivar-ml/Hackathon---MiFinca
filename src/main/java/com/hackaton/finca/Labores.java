package com.hackaton.finca;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Catálogo de trabajos por producto. Se guarda el nombre tal como está aquí, para poder contarlos. */
final class Labores {

  static final String FUMIGACION = "Fumigación";
  static final String ABONADO = "Abonado";

  private static final List<String> GENERALES = List.of(
      "Limpieza", "Arreglo de cercas", "Mantenimiento", "Transporte", "Análisis de suelo");

  private static final Map<String, List<String>> POR_PRODUCTO = new LinkedHashMap<>();

  static {
    POR_PRODUCTO.put("Cacao", List.of("Siembra", "Injerto", "Poda", "Deshierba", ABONADO, FUMIGACION, "Riego",
        "Drenaje", "Retiro de mazorcas enfermas", "Cosecha", "Fermentación", "Secado"));
    POR_PRODUCTO.put("Plátano", List.of("Siembra", "Deshije", "Deshoje", "Deschante", "Enfunde", "Apuntalado",
        "Desflore", "Deshierba", ABONADO, FUMIGACION, "Riego", "Drenaje", "Cosecha", "Empaque"));
    POR_PRODUCTO.put("Ganado", List.of("Ordeño", "Vacunación", "Desparasitación", "Baño contra garrapatas",
        "Curación", "Vitaminas", "Inseminación", "Monta", "Chequeo de preñez", "Parto", "Destete", "Pesaje",
        "Alimentación", "Cambio de potrero", "Muerte"));
  }

  private Labores() {}

  /** Los trabajos que pueden hacerse en una finca que produce esto. */
  static List<String> de(List<String> productos) {
    Set<String> lista = new LinkedHashSet<>();
    productos.forEach(p -> lista.addAll(POR_PRODUCTO.getOrDefault(p, List.of())));
    lista.addAll(GENERALES);
    return List.copyOf(lista);
  }

  /** El producto al que pertenece el trabajo, si solo puede ser uno: el enfunde siempre es del plátano. */
  static String productoDe(String labor, List<String> destinos) {
    if (labor == null || GENERALES.contains(labor)) {
      return null;
    }
    List<String> posibles = new ArrayList<>();
    POR_PRODUCTO.forEach((producto, labores) -> {
      if (destinos.contains(producto) && labores.contains(labor)) {
        posibles.add(producto);
      }
    });
    return posibles.size() == 1 ? posibles.getFirst() : null;
  }

  /** Corrige el tipo que dio la IA, o lo completa: si se sabe qué trabajo fue, no hace falta preguntarlo. */
  static String eventoDe(String labor, String evento) {
    if (labor == null || (evento != null && !evento.equals("ACTIVIDAD"))) {
      return evento;
    }
    return switch (labor) {
      case "Cosecha", "Ordeño" -> "COSECHA";
      case "Vacunación" -> "VACUNA";
      case "Parto" -> "PARTO";
      case "Desparasitación", "Baño contra garrapatas", "Curación", "Vitaminas" -> "TRATAMIENTO";
      default -> "ACTIVIDAD";
    };
  }
}
