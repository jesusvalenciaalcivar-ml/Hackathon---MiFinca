package com.mifinca;

import static com.mifinca.Registro.Evento.VENTA;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Entrega al panel todo lo que muestra, ya calculado.
 * Los cálculos se hacen aquí, nunca en la IA: la IA solo convierte la frase del agricultor en campos.
 * El panel (index.html) pide GET /api/panel cada 3 segundos y el cálculo se rehace desde cero cada vez,
 * así una anotación nueva aparece sola, sin recargar la página.
 */
@RestController
class PanelController {
    /** Un destino con su monto, ej. ("Cacao", 120). */
    record Monto(String destino, BigDecimal monto) {}

    /**
     * Lo que recibe el panel, en JSON.
     * finca: la ficha. total: suma de todos los balances. balances: ganancia (+) o pérdida (−) por destino.
     * quimicos: gasto en químicos por destino. proximas: fechas pendientes. ultimas: las 5 anotaciones más recientes.
     */
    record Panel(Finca finca, BigDecimal total, List<Monto> balances, List<Monto> quimicos,
                 List<Registro> proximas, List<Registro> ultimas) {}

    private final FincaRepository fincas;
    private final RegistroRepository registros;

    PanelController(FincaRepository fincas, RegistroRepository registros) {
        this.fincas = fincas;
        this.registros = registros;
    }

    /** GET /api/panel?finca=CODIGO. Un código que no existe no muestra nada: responde 404. */
    @GetMapping("/api/panel")
    ResponseEntity<Panel> panel(@RequestParam(defaultValue = "") String finca) {
        return ResponseEntity.of(fincas.findById(finca)
            .map(f -> armar(f, registros.findByFincaIdOrderByIdDesc(f.fincaId), LocalDate.now())));
    }

    /**
     * Hace todas las cuentas del panel. No toca la base, por eso se prueba fácil (ver PanelControllerTest).
     * registros: los de la finca, del más reciente al más antiguo. hoy: para saber qué fechas ya pasaron.
     */
    static Panel armar(Finca finca, List<Registro> registros, LocalDate hoy) {
        // 1. Solo cuenta lo que el agricultor confirmó.
        var confirmados = registros.stream().filter(r -> r.estado == Registro.Estado.CONFIRMADO).toList();

        // Las cuentas se agrupan por clave ("platano"); "nombres" guarda cómo se muestra cada una ("Plátano").
        Map<String, String> nombres = new HashMap<>();
        Map<String, BigDecimal> balances = new HashMap<>(), quimicos = new HashMap<>();

        // 2. Lo que produce la finca aparece desde el inicio en $0, aunque todavía no tenga anotaciones.
        for (var p : finca.produce) {
            nombres.put(clave(p.nombre), p.nombre);
            balances.put(clave(p.nombre), BigDecimal.ZERO);
        }

        // 3. Cada anotación suma (venta) o resta (todo lo demás) en su destino. Sin monto = $0.
        for (var r : confirmados) {
            var k = clave(r.destino);
            var monto = r.monto == null ? BigDecimal.ZERO : r.monto;
            nombres.putIfAbsent(k, r.destino.trim());
            balances.merge(k, r.evento == VENTA ? monto : monto.negate(), BigDecimal::add);
            // 4. Los gastos de categoría QUIMICO también se suman aparte.
            if (r.evento != VENTA && r.categoria == Registro.Categoria.QUIMICO)
                quimicos.merge(k, monto, BigDecimal::add);
        }

        // 5. Próximas fechas: desde hoy en adelante, la más cercana primero. Las que ya pasaron no salen.
        var proximas = confirmados.stream()
            .filter(r -> r.proximaFecha != null && !r.proximaFecha.isBefore(hoy))
            .sorted(Comparator.comparing((Registro r) -> r.proximaFecha))
            .toList();

        // 6. Total = suma de los balances. Últimas = las 5 primeras (la lista ya viene de la más reciente).
        return new Panel(finca,
            balances.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add),
            deMayorAMenor(balances, nombres), deMayorAMenor(quimicos, nombres), proximas,
            confirmados.stream().limit(5).toList());
    }

    /** Quita espacios, tildes y mayúsculas: "Plátano", "platano " y "PLÁTANO" dan la misma clave "platano". */
    static String clave(String destino) {
        return Normalizer.normalize(destino.trim(), Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    /** Pasa las cuentas a una lista ordenada de mayor a menor (lo que más gana arriba); si empatan, por nombre. */
    private static List<Monto> deMayorAMenor(Map<String, BigDecimal> montos, Map<String, String> nombres) {
        return montos.entrySet().stream()
            .map(e -> new Monto(nombres.get(e.getKey()), e.getValue()))
            .sorted(Comparator.comparing(Monto::monto).reversed().thenComparing(Monto::destino))
            .toList();
    }
}
