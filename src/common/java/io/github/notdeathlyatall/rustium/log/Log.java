package io.github.notdeathlyatall.rustium.log;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Rustium's logging facade.
 *
 * <p>Log4j2 is shipped by every supported Minecraft version (1.8.9 through
 * 26.x), so Rustium never needs its own logging dependency. Every line Rustium
 * writes is greppable by the {@code Rustium} logger name, which is what players
 * and other mod authors should search for when reporting a conflict.
 */
public final class Log {
	private static final Logger LOGGER = LogManager.getLogger("Rustium");

	private Log() {
	}

	public static void info(String message) {
		LOGGER.info(message);
	}

	public static void warn(String message) {
		LOGGER.warn(message);
	}

	public static void warn(String message, Throwable throwable) {
		LOGGER.warn(message, throwable);
	}

	public static void error(String message, Throwable throwable) {
		LOGGER.error(message, throwable);
	}
}
