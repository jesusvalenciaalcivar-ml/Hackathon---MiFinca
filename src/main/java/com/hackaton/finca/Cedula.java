package com.hackaton.finca;

/**
 * Revisa que un número pueda ser una cédula ecuatoriana: provincia, tercer dígito y dígito verificador.
 * No comprueba que sea de quien la escribe: para eso haría falta consultar al Registro Civil.
 */
final class Cedula {

  private Cedula() {}

  /** Solo los dígitos: la gente la escribe con espacios o guion. */
  static String limpiar(String texto) {
    return texto.replaceAll("[\\s.-]", "").replaceAll("^\\D+|\\D+$", "");
  }

  static boolean valida(String cedula) {
    if (!cedula.matches("[0-9]{10}") || cedula.matches("(.)\\1{9}")) {
      return false;
    }
    int provincia = Integer.parseInt(cedula.substring(0, 2));
    // 01 a 24 son las provincias; 30 es para ecuatorianos registrados en el exterior.
    if ((provincia < 1 || provincia > 24) && provincia != 30 || cedula.charAt(2) > '5') {
      return false;
    }
    return cedula.charAt(9) - '0' == verificador(cedula);
  }

  static int verificador(String cedula) {
    int suma = 0;
    for (int i = 0; i < 9; i++) {
      int n = (cedula.charAt(i) - '0') * (i % 2 == 0 ? 2 : 1);
      suma += n > 9 ? n - 9 : n;
    }
    return (10 - suma % 10) % 10;
  }
}
