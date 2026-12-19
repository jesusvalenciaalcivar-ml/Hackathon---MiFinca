package com.mifinca;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Guarda y busca anotaciones en la base. Spring escribe el código por nosotros.
 * El bot usa save(registro); el panel usa el método de abajo.
 */
public interface RegistroRepository extends JpaRepository<Registro, Long> {
    /** Todas las anotaciones de una finca, de la más reciente a la más antigua. Spring arma la consulta a partir del nombre. */
    List<Registro> findByFincaIdOrderByIdDesc(String fincaId);
}
