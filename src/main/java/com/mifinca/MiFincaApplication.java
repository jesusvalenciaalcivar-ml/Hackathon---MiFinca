package com.mifinca;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Punto de arranque. Al ejecutarlo, Spring:
 * 1. Lee la configuración (application.properties y el archivo .env).
 * 2. Abre la base H2 en la carpeta data/ y crea las tablas que falten.
 * 3. Carga los datos de ejemplo si faltan (DatosEjemplo).
 * 4. Levanta el servidor web en el puerto 8081: el panel (index.html) y su API (PanelController).
 */
@SpringBootApplication
public class    MiFincaApplication {
    public static void main(String[] args) {
        SpringApplication.run(MiFincaApplication.class, args);
    }
}
