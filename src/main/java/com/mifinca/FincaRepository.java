package com.mifinca;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Guarda y busca fichas de finca en la base. Spring escribe el código por nosotros.
 * El bot usa save(finca); el panel usa findById(codigo).
 */
public interface FincaRepository extends JpaRepository<Finca, String> {}
