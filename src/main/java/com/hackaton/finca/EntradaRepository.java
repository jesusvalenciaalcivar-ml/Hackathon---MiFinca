package com.hackaton.finca;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EntradaRepository extends JpaRepository<Entrada, Long> {

  Optional<Entrada> findFirstByOrderByIdAsc();
}
