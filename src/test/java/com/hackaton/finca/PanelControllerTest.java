package com.hackaton.finca;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Cuentas del panel, sin base de datos ni servidor. */
class PanelControllerTest {

  private static final LocalDate HOY = LocalDate.of(2026, 12, 19);

  private static Finca finca(boolean platano, boolean cacao, boolean ganado) {
    Finca f = new Finca("f", null, "San José");
    f.setPlatano(platano);
    f.setCacao(cacao);
    f.setGanado(ganado);
    return f;
  }

  private static PanelController.Panel panel(Finca f, List<Registro> datos) {
    return PanelController.armar(f, datos, HOY, true);
  }

  private static List<String> filas(List<PanelController.Monto> montos) {
    return montos.stream().map(m -> m.destino() + " " + m.monto().toPlainString()).toList();
  }

  @Test
  void numerosInicialesDeLaDemo() {
    PanelController.Panel p = panel(finca(true, true, true), DatosEjemplo.lista("f", HOY));
    assertThat(filas(p.balances())).containsExactly("Cacao 120", "Ganado 43", "Plátano -15");
    assertThat(p.total()).isEqualByComparingTo("148");
    assertThat(filas(p.quimicos())).containsExactly("Plátano 85", "Cacao 30");
    assertThat(p.proximas()).extracting(PanelController.Anotacion::nota).containsExactly("Desparasitar a Lola");
    assertThat(p.ultimas()).hasSize(5);
    assertThat(p.finca().nombre()).isEqualTo("Finca San José");
    assertThat(p.cosechas()).containsExactly(new BalanceServicio.Cosecha("Cacao", "2 quintales"),
        new BalanceServicio.Cosecha("Leche, Ganado", "20 litros"));
    assertThat(p.trabajos()).extracting(BalanceServicio.Trabajo::labor).containsExactly("Abonado", "Deshierba",
        "Retiro de mazorcas enfermas", "Desparasitación", "Enfunde", "Fumigación");
    assertThat(p.problemas()).extracting(PanelController.Problema::problema).containsExactly("monilia", "sigatoka");
    assertThat(p.ambiente()).isEqualTo(new PanelController.Ambiente(2, 0, null)); // Sin hectáreas no se divide.
  }

  @Test
  void losAnimalesSumanEnGanadoYLosDestinosSeJuntan() {
    List<Registro> datos = new ArrayList<>(DatosEjemplo.lista("f", HOY));
    datos.add(DatosEjemplo.r("f", HOY, "Lola", "VACUNA", "SANIDAD", 3, "Vacuna a Lola", HOY.minusDays(1)));
    datos.add(DatosEjemplo.r("f", HOY, "platano ", "VENTA", "OTRO", 10, "Venta", null));
    PanelController.Panel p = panel(finca(true, true, true), datos);
    assertThat(filas(p.balances())).containsExactly("Cacao 120", "Ganado 40", "Plátano -5");
    assertThat(p.proximas()).hasSize(1); // La fecha que ya pasó no sale.
  }

  @Test
  void unaFincaNuevaDeSoloCacaoMuestraCacaoEnCero() {
    assertThat(filas(panel(finca(false, true, false), List.of()).balances())).containsExactly("Cacao 0");
  }

  @Test
  void lasCosechasDelMesSeSumanSinTocarElDinero() {
    Registro a = DatosEjemplo.r("f", HOY, "Cacao", "COSECHA", "OTRO", null, "Cosecha", null);
    Registro b = DatosEjemplo.r("f", HOY, "Cacao", "COSECHA", "OTRO", null, "Cosecha", null);
    Registro vieja = DatosEjemplo.r("f", HOY.minusMonths(1), "Cacao", "COSECHA", "OTRO", null, "Cosecha", null);
    for (Registro r : List.of(a, b, vieja)) {
      r.setCantidad(BigDecimal.ONE);
      r.setUnidad("quintal");
    }
    PanelController.Panel p = panel(finca(false, true, false), List.of(vieja, a, b));
    assertThat(p.cosechas()).containsExactly(new BalanceServicio.Cosecha("Cacao", "2 quintales"));
    assertThat(p.total()).isEqualByComparingTo("0");
  }
}
