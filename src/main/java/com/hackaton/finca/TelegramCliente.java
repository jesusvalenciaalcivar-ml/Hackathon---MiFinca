package com.hackaton.finca;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Las pocas llamadas que usamos de la API de Telegram. */
@Component
public class TelegramCliente {

  private static final int ESPERA_SEGUNDOS = 25;

  private final RestClient http;
  private final JsonMapper json = JsonMapper.builder().build();
  private final String url;
  private final String token;

  public TelegramCliente(@Value("${app.telegram.url}") String url,
      @Value("${app.telegram.token}") String token) {
    var fabrica = new JdkClientHttpRequestFactory(
        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    fabrica.setReadTimeout(Duration.ofSeconds(ESPERA_SEGUNDOS + 15));
    this.http = RestClient.builder().requestFactory(fabrica).build();
    this.url = url;
    this.token = token.strip();
  }

  public boolean configurado() {
    return !token.isEmpty();
  }

  /** Espera mensajes nuevos; no necesita una dirección pública. */
  public JsonNode novedades(long desde) {
    return llamar("getUpdates", Map.of("offset", desde, "timeout", ESPERA_SEGUNDOS,
        "allowed_updates", List.of("message", "callback_query")));
  }

  public void enviar(long chat, String texto) {
    llamar("sendMessage", Map.of("chat_id", chat, "text", html(texto), "parse_mode", "HTML",
        "link_preview_options", Map.of("is_disabled", true)));
  }

  public void borrar(long chat, long mensaje) {
    llamar("deleteMessage", Map.of("chat_id", chat, "message_id", mensaje));
  }

  public void enviarConfirmacion(long chat, String texto, long registroId) {
    // Un botón por fila: ocupa todo el ancho y es más fácil de ver y tocar.
    enviarConBotones(chat, texto, List.of(
        List.of(Map.of("text", "✅ SÍ, GUÁRDALO", "callback_data", "ok:" + registroId)),
        List.of(Map.of("text", "❌ NO, ESTÁ MAL", "callback_data", "no:" + registroId))));
  }

  public void enviarConBotones(long chat, String texto, List<List<Map<String, String>>> filas) {
    llamar("sendMessage", Map.of("chat_id", chat, "text", html(texto), "parse_mode", "HTML",
        "reply_markup", Map.of("inline_keyboard", filas)));
  }

  public void editarConBotones(long chat, long mensaje, String texto, List<List<Map<String, String>>> filas) {
    llamar("editMessageText", Map.of("chat_id", chat, "message_id", mensaje, "text", html(texto),
        "parse_mode", "HTML",
        "reply_markup", Map.of("inline_keyboard", filas)));
  }

  /** Cambia el mensaje y, de paso, quita los botones. */
  public void editar(long chat, long mensaje, String texto) {
    llamar("editMessageText", Map.of("chat_id", chat, "message_id", mensaje, "text", html(texto),
        "parse_mode", "HTML"));
  }

  public void cerrarBoton(String callbackId) {
    llamar("answerCallbackQuery", Map.of("callback_query_id", callbackId));
  }

  public byte[] descargar(String archivoId) {
    String ruta = llamar("getFile", Map.of("file_id", archivoId)).path("file_path").asString("");
    return http.get().uri(URI.create(url + "/file/bot" + token + "/" + ruta))
        .retrieve().body(byte[].class);
  }

  /** Las direcciones llevan el token: hay que limpiar todo texto antes de escribirlo en el registro. */
  public String sinToken(String texto) {
    return texto == null || token.isEmpty() ? String.valueOf(texto) : texto.replace(token, "***");
  }

  /** Lo que escribió la gente nunca se interpreta como formato; solo ⟦ ⟧ se vuelve negrita. */
  private static String html(String texto) {
    return texto.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replaceAll("⟦([^⟦⟧]*)⟧", "<b>$1</b>");
  }

  private JsonNode llamar(String metodo, Map<String, Object> datos) {
    byte[] respuesta = http.post().uri(URI.create(url + "/bot" + token + "/" + metodo))
        .contentType(MediaType.APPLICATION_JSON).body(datos)
        .retrieve().body(byte[].class);
    return json.readTree(respuesta).path("result");
  }
}
