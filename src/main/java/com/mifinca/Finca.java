package com.mifinca;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.Set;

/**
 * Ficha de la finca: la llena el bot (A) cuando el agricultor se registra.
 * Es una fila de la tabla "finca"; lo que produce va en la tabla "finca_produce".
 * Los nombres de los campos se acuerdan con A.
 */
@Entity
public class Finca {
    /** Lo que puede producir una finca. */
    public enum Producto {
        CACAO("Cacao"), PLATANO("Plátano"), GANADO("Ganado");

        /** Como se escribe en el destino de las anotaciones y en el panel. */
        public final String nombre;

        Producto(String nombre) { this.nombre = nombre; }
    }

    /** Código difícil de adivinar, ej. "sanjose-x4p9". Es la llave del enlace del panel: quien lo tiene, ve la finca. */
    @Id public String fincaId;

    /** Nombre de la finca, ej. "Finca San José". */
    @Column(nullable = false) public String nombre;

    /** Nombre del dueño. Puede quedar vacío. */
    public String dueno;

    /** Tamaño en hectáreas. Puede quedar vacío. */
    public BigDecimal hectareas;

    /** Uno o varios productos: hay quien solo tiene cacao, o solo ganado. El panel muestra una fila por cada uno. */
    @ElementCollection(fetch = FetchType.EAGER) @Enumerated(EnumType.STRING)
    public Set<Producto> produce = EnumSet.noneOf(Producto.class);
}
