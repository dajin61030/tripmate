package com.tripmate;

import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.net.URI;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class TripmateApplication {

	private static final Logger log = LoggerFactory.getLogger(TripmateApplication.class);

	public static void main(String[] args) {
		SpringApplication application = new SpringApplication(TripmateApplication.class);
		application.setHeadless(GraphicsEnvironment.isHeadless());

		var context = application.run(args);
		int port = context.getEnvironment().getProperty("local.server.port", Integer.class, -1);
		if (port == 8080 && Desktop.isDesktopSupported()) {
			openLocalHomePage();
		}
	}

	private static void openLocalHomePage() {
		try {
			Desktop desktop = Desktop.getDesktop();
			if (desktop.isSupported(Desktop.Action.BROWSE)) {
				desktop.browse(URI.create("http://localhost:8080"));
			}
		} catch (IOException | UnsupportedOperationException | SecurityException exception) {
			log.warn("Could not open http://localhost:8080 in the default browser", exception);
		}
	}

}
