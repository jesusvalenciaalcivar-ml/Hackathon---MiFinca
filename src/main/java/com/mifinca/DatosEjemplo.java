package com.mifinca;

import static com.mifinca.Registro.Categoria.*;
import static com.mifinca.Registro.Evento.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Datos de ejemplo de la Finca San José. Son ficticios y el panel lo dice ("Son datos de ejemplo").
 * Se cargan al arrancar, solo si faltan, para no duplicarlos cada vez que se reinicia.
 * Con ellos el panel arranca en: Cacao gana $120, Plátano pierde $15, Ganado gana $43, total $148.
 */
@Component
class DatosEjemplo implements ApplicationRunner {
    private final FincaRepository fincas;
    private final RegistroRepository repo;
    /** El código de la finca de ejemplo: viene de FINCA_ID en el archivo .env. */
    private final String fincaId;

    DatosEjemplo(FincaRepository fincas, RegistroRepository repo, @Value("${finca.id}") String fincaId) {
        this.fincas = fincas;
        this.repo = repo;
        this.fincaId = fincaId;
    }

    /** Spring lo llama una vez, al terminar de arrancar. */
    @Override
    public void run(ApplicationArguments args) {
        if (!fincas.existsById(fincaId)) fincas.save(finca(fincaId));
        if (repo.count() == 0) repo.saveAll(lista(fincaId, LocalDate.now()));
    }

    /** Ficha de ejemplo: produce los tres. */
    static Finca finca(String fincaId) {
        var f = new Finca();
        f.fincaId = fincaId;
        f.nombre = "Finca San José";
        f.dueno = "José";
        f.hectareas = BigDecimal.valueOf(12);
        f.produce = EnumSet.allOf(Finca.Producto.class);
        return f;
    }

    /**
     * Anotaciones de ejemplo, en el orden en que se anotaron (de la más antigua a la más reciente).
     * Las fechas se cuentan desde hoy, así el ejemplo siempre parece reciente.
     */
    static List<Registro> lista(String fincaId, LocalDate hoy) {
        return List.of(
            // r(finca, fecha, destino, evento, categoría, monto, nota, próxima fecha)
            r(fincaId, hoy.minusDays(12), "Cacao", GASTO, QUIMICO, 30, "Fertilizante", null),
            r(fincaId, hoy.minusDays(10), "Plátano", GASTO, QUIMICO, 85, "Fungicida", null),
            r(fincaId, hoy.minusDays(8), "Cacao", GASTO, JORNAL, 50, "Limpieza del cacao", null),
            r(fincaId, hoy.minusDays(6), "Plátano", VENTA, OTRO, 70, "Venta de plátano", null),
            r(fincaId, hoy.minusDays(4), "Cacao", VENTA, OTRO, 200, "Venta de cacao", null),
            r(fincaId, hoy.minusDays(2), "Ganado", VENTA, OTRO, 43, "Venta de leche de Lola", null),
            r(fincaId, hoy.minusDays(1), "Ganado", TRATAMIENTO, SANIDAD, null, "Desparasitar a Lola", hoy.plusDays(1)));
    }

    /** Arma una anotación ya confirmada. También lo usan las pruebas. monto null = sin monto. */
    static Registro r(String fincaId, LocalDate fecha, String destino, Registro.Evento evento,
                      Registro.Categoria categoria, Integer monto, String nota, LocalDate proximaFecha) {
        var r = new Registro();
        r.fincaId = fincaId;
        r.fecha = fecha;
        r.destino = destino;
        r.evento = evento;
        r.categoria = categoria;
        r.monto = monto == null ? null : BigDecimal.valueOf(monto);
        r.nota = nota;
        r.proximaFecha = proximaFecha;
        r.estado = Registro.Estado.CONFIRMADO;
        return r;
    }
}
