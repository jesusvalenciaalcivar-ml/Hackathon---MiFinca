package com.hackaton.finca;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/**
 * Dos hilos: uno recibe de Telegram y guarda en la cola; el otro procesa la cola en orden.
 * Así, si la IA se satura o se cae el internet, los mensajes esperan en la base y no se pierden.
 */
@Component
public class BotPoller {

  private static final Logger log = LoggerFactory.getLogger(BotPoller.class);
  private static final long PAUSA_TRAS_ERROR_MS = 3000;
  private static final long PAUSA_COLA_VACIA_MS = 300;
  private static final int MAX_INTENTOS = 3;

  private final TelegramCliente telegram;
  private final BotServicio bot;
  private final EntradaRepository entradas;
  private final long esperaReintento;
  private volatile boolean activo;
  private Thread receptor;
  private Thread procesador;

  public BotPoller(TelegramCliente telegram, BotServicio bot, EntradaRepository entradas,
      @Value("${app.reintento-ms}") long esperaReintento) {
    this.telegram = telegram;
    this.bot = bot;
    this.entradas = entradas;
    this.esperaReintento = esperaReintento;
  }

  @EventListener(ApplicationReadyEvent.class)
  void iniciar() {
    if (!telegram.configurado()) {
      log.warn("Sin token de Telegram: el bot queda apagado y el panel funciona igual.");
      return;
    }
    activo = true;
    receptor = Thread.ofPlatform().daemon().name("bot-recibe").start(this::escuchar);
    procesador = Thread.ofPlatform().daemon().name("bot-procesa").start(this::vaciarCola);
    log.info("Bot de Telegram encendido.");
  }

  @PreDestroy
  void detener() {
    activo = false;
    if (receptor != null) {
      receptor.interrupt();
      procesador.interrupt();
    }
  }

  private void escuchar() {
    long siguiente = 0;
    while (activo) {
      try {
        for (JsonNode novedad : telegram.novedades(siguiente)) {
          atender(novedad);
          siguiente = novedad.path("update_id").asLong(0) + 1;
        }
      } catch (RuntimeException e) {
        if (!activo) {
          return;
        }
        log.warn("{}", explicar(e));
        pausar(PAUSA_TRAS_ERROR_MS);
      }
    }
  }

  /** Un mensaje que falla no debe detener el bot. */
  private void atender(JsonNode novedad) {
    try {
      bot.recibir(novedad);
    } catch (DataAccessException e) {
      throw e; // No se pudo guardar: Telegram lo entregará otra vez.
    } catch (RuntimeException e) {
      log.error("No pude atender un mensaje: {}", telegram.sinToken(e.toString()));
    }
  }

  private void vaciarCola() {
    while (activo) {
      try {
        Entrada entrada = entradas.findFirstByOrderByIdAsc().orElse(null);
        if (entrada == null) {
          pausar(PAUSA_COLA_VACIA_MS);
        } else if (procesar(entrada)) {
          entradas.deleteById(entrada.getId());
        } else {
          pausar(esperaReintento);
        }
      } catch (RuntimeException e) {
        if (activo) {
          log.error("Problema con la cola: {}", telegram.sinToken(e.toString()));
          pausar(PAUSA_TRAS_ERROR_MS);
        }
      }
    }
  }

  /** Devuelve true si el mensaje ya puede salir de la cola. */
  private boolean procesar(Entrada entrada) {
    try {
      bot.procesarEntrada(entrada);
      return true;
    } catch (RuntimeException e) {
      if (!activo) {
        return false;
      }
      log.warn("Mensaje en espera: {}", telegram.sinToken(e.toString()));
      if (!esPasajero(e)) {
        entrada.setIntentos(entrada.getIntentos() + 1);
      }
      boolean rendirse = entrada.getIntentos() >= MAX_INTENTOS;
      avisar(entrada, rendirse);
      entradas.save(entrada);
      return rendirse;
    }
  }

  private void avisar(Entrada entrada, boolean rendirse) {
    try {
      if (rendirse) {
        bot.avisarFallo(entrada.getChatId());
      } else if (!entrada.isAvisado()) {
        bot.avisarEspera(entrada.getChatId());
        entrada.setAvisado(true);
      }
    } catch (RuntimeException e) {
      log.warn("No pude avisar al agricultor: {}", telegram.sinToken(e.toString()));
    }
  }

  /** Sin internet, límite de la IA o servicio caído: se reintenta hasta que vuelva. */
  private static boolean esPasajero(RuntimeException e) {
    if (e instanceof RestClientResponseException r) {
      int codigo = r.getStatusCode().value();
      return codigo == 429 || codigo >= 500;
    }
    return e instanceof ResourceAccessException;
  }

  private String explicar(RuntimeException e) {
    int codigo = e instanceof RestClientResponseException r ? r.getStatusCode().value() : 0;
    return switch (codigo) {
      case 401, 404 -> "Telegram rechazó el token. Revisa app.telegram.token en secretos.properties.";
      case 409 -> "Otro programa está usando este mismo bot. Cada laptop necesita su propio token.";
      default -> "Sin conexión con Telegram, reintentando: " + telegram.sinToken(e.toString());
    };
  }

  private void pausar(long milisegundos) {
    try {
      Thread.sleep(milisegundos);
    } catch (InterruptedException e) {
      activo = false;
    }
  }
}
