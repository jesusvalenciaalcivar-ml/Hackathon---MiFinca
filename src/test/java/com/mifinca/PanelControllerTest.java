package com.mifinca;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Pruebas de las cuentas del panel (PanelController.armar), sin base de datos ni servidor.
 * Se corren con: mvnw test
 */
class PanelControllerTest {
    /** Fecha fija, así las pruebas dan lo mismo cualquier día. */
    static final LocalDate HOY = LocalDate.of(2026, 12, 19);
    static final Finca SAN_JOSE = DatosEjemplo.finca("f");

    /** Balance de un destino en el panel; falla si el destino no aparece. */
    static BigDecimal balance(PanelController.Panel p, String destino) {
        return p.balances().stream().filter(m -> m.destino().equals(destino)).findFirst().orElseThrow().monto();
    }

    /** Las anotaciones de ejemplo como las entrega la base: de la más reciente a la más antigua. */
    static List<Registro> datosEjemplo() {
        return new ArrayList<>(DatosEjemplo.lista("f", HOY).reversed());
    }

    /** Con los datos de ejemplo salen los números de la guía. */
    @Test
    void numerosInicialesDeLaGuia() {
        var p = PanelController.armar(SAN_JOSE, datosEjemplo(), HOY);

        assertThat(balance(p, "Cacao")).isEqualByComparingTo("120");
        assertThat(balance(p, "Plátano")).isEqualByComparingTo("-15");
        assertThat(balance(p, "Ganado")).isEqualByComparingTo("43");
        assertThat(p.balances()).hasSize(3);
        assertThat(p.total()).isEqualByComparingTo("148");
        assertThat(p.quimicos()).extracting(PanelController.Monto::destino).containsExactly("Plátano", "Cacao");
        assertThat(p.quimicos()).extracting(m -> m.monto().intValue()).containsExactly(85, 30);
        assertThat(p.proximas()).extracting(r -> r.proximaFecha).containsExactly(HOY.plusDays(1));
        assertThat(p.ultimas()).hasSize(5).first().extracting(r -> r.nota).isEqualTo("Desparasitar a Lola");
    }

    /** La demo en vivo: una vacuna de $3 baja Ganado de $43 a $40. Lo pendiente y las fechas pasadas no cuentan. */
    @Test
    void laVacunaDeLolaBajaAlGanadoYLoPendienteNoCuenta() {
        var datos = datosEjemplo();
        var vacuna = DatosEjemplo.r("f", HOY, "Ganado", Registro.Evento.VACUNA, Registro.Categoria.SANIDAD, 3, "Vacuna", null);
        var pendiente = DatosEjemplo.r("f", HOY, "Ganado", Registro.Evento.VENTA, Registro.Categoria.OTRO, 100, "Sin confirmar", HOY);
        pendiente.estado = Registro.Estado.PENDIENTE;
        var pasada = DatosEjemplo.r("f", HOY, "Cacao", Registro.Evento.PARTO, Registro.Categoria.OTRO, null, "Ya pasó", HOY.minusDays(1));
        datos.addAll(0, List.of(pendiente, vacuna, pasada));

        var p = PanelController.armar(SAN_JOSE, datos, HOY);

        assertThat(balance(p, "Ganado")).isEqualByComparingTo("40");
        assertThat(p.total()).isEqualByComparingTo("145");
        assertThat(p.proximas()).extracting(r -> r.nota).containsExactly("Desparasitar a Lola");
        assertThat(p.ultimas().getFirst().nota).isEqualTo("Vacuna");
    }

    /** Una finca que solo produce cacao ve solo cacao, en $0 mientras no anote nada. */
    @Test
    void unaFincaSoloDeCacaoSinAnotacionesMuestraCacaoEnCero() {
        var soloCacao = DatosEjemplo.finca("f");
        soloCacao.produce = EnumSet.of(Finca.Producto.CACAO);

        var p = PanelController.armar(soloCacao, List.of(), HOY);

        assertThat(p.balances()).extracting(PanelController.Monto::destino).containsExactly("Cacao");
        assertThat(p.total()).isEqualByComparingTo("0");
    }

    /** Si la IA escribe "platano " o "PLÁTANO", se suma en la misma fila "Plátano". */
    @Test
    void elMismoDestinoEscritoDistintoSeJuntaEnUnaFila() {
        var datos = List.of(
            DatosEjemplo.r("f", HOY, "platano ", Registro.Evento.VENTA, Registro.Categoria.OTRO, 10, "Venta", null),
            DatosEjemplo.r("f", HOY, "PLÁTANO", Registro.Evento.GASTO, Registro.Categoria.QUIMICO, 4, "Fungicida", null));

        var p = PanelController.armar(SAN_JOSE, datos, HOY);

        assertThat(p.balances()).extracting(PanelController.Monto::destino).containsExactly("Plátano", "Cacao", "Ganado");
        assertThat(balance(p, "Plátano")).isEqualByComparingTo("6");
        assertThat(p.quimicos()).extracting(PanelController.Monto::destino).containsExactly("Plátano");
    }
}
