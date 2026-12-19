package com.hackaton.finca;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RegistroRepository extends JpaRepository<Registro, Long> {

  List<Registro> findByFincaIdAndEstado(String fincaId, String estado);

  /** Las anotaciones de ejemplo: no las escribió ningún chat. */
  List<Registro> findByFincaIdAndChatIdIsNull(String fincaId);
}
