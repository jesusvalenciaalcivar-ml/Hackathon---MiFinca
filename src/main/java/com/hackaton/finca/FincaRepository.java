package com.hackaton.finca;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FincaRepository extends JpaRepository<Finca, String> {

  /** Todas las de una persona, también las que no terminó de registrar. */
  List<Finca> findByChatIdOrderByNombre(Long chatId);
}
