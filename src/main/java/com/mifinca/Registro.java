package com.mifinca;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Una anotación del cuaderno de la finca: un gasto, una venta, una vacuna, un parto o un tratamiento.
 * La guarda el bot (A) cuando el agricultor confirma lo que la IA entendió de su mensaje.
 * Es una fila de la tabla "registro". Los nombres de los campos son los acordados con A: no se cambian sin avisar.
 */
@Entity
public class    Registro {
    /** Qué pasó. Solo VENTA cuenta como ingreso; cualquier otro evento con monto cuenta como gasto. */
    public enum Evento { GASTO, VENTA, VACUNA, PARTO, TRATAMIENTO }

    /** Tipo de gasto. Los QUIMICO forman el cuadro "Gasto en químicos" del panel. */
    public enum Categoria { QUIMICO, SANIDAD, JORNAL, OTRO }

    /** PENDIENTE: la IA lo entendió pero el agricultor aún no confirma. El panel solo cuenta los CONFIRMADO. */
    public enum Estado { PENDIENTE, CONFIRMADO }

    /** Lo pone la base. Como crece con cada anotación, también dice cuál es la más reciente. */
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;

    /** A qué finca pertenece: el mismo código que Finca.fincaId. */
    @Column(nullable = false) public String fincaId;

    /** Día en que pasó. */
    @Column(nullable = false) public LocalDate fecha;

    /** De qué es: "Cacao", "Plátano", "Ganado" o "Finca general". Los animales van como "Ganado" y su nombre en la nota. */
    @Column(nullable = false) public String destino;

    /** Se guarda como texto ("VENTA"), así la base rechaza cualquier valor que no esté en la lista. */
    @Enumerated(EnumType.STRING) @Column(nullable = false) public Evento evento;

    /** Puede quedar vacío, por ejemplo en una venta. */
    @Enumerated(EnumType.STRING) public Categoria categoria;

    /** Dólares. Si está vacío cuenta como $0 (ej. desparasitar con un producto que ya tenía). */
    public BigDecimal monto;

    /** Cantidad y unidad, ej. 3 quintales. El panel todavía no las usa. */
    public BigDecimal cantidad;
    public String unidad;

    /** Texto corto que se lee en el panel, ej. "Vacuna a Lola". */
    public String nota;

    /** Cuándo toca lo siguiente (próxima dosis, próxima fumigación). Sale en "Próximas fechas". */
    public LocalDate proximaFecha;

    @Enumerated(EnumType.STRING) @Column(nullable = false) public Estado estado;
}
