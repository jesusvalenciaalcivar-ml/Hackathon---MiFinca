package com.hackaton.finca;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AccesoRepository extends JpaRepository<Acceso, String> {

  Optional<Acceso> findByIdAndTipoAndVenceAfter(String id, String tipo, Instant ahora);

  /** Devuelve 1 solo a quien lo borró: si el enlace se abre dos veces a la vez, gana una. */
  @Modifying
  @Query("delete from Acceso a where a.id = :id")
  int borrar(String id);

  @Modifying
  @Query("delete from Acceso a where a.vence < :ahora")
  int borrarVencidos(Instant ahora);
}
