package com.teamranks.service;

import com.teamranks.storage.YamlFileStore;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Single-threaded background writer for atomic YAML saves.
 * Callers snapshot state on the main thread, serialize to a YAML string, and submit here.
 */
public final class AsyncSaveQueue {

    private final ExecutorService executor;
    private final Logger logger;

    public AsyncSaveQueue(Logger logger) {
        this.logger = logger;
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "TeamRanks-IO");
            t.setDaemon(true);
            return t;
        });
    }

    public void enqueue(Path target, String yamlContent) {
        executor.execute(() -> writeSafe(target, yamlContent));
    }

    public void writeNow(Path target, String yamlContent) {
        writeSafe(target, yamlContent);
    }

    public void shutdownAndAwait() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                logger.warning("Timed out waiting for async save queue to finish; forcing shutdown.");
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }

    private void writeSafe(Path target, String yamlContent) {
        try {
            YamlFileStore.writeAtomically(target, yamlContent);
        } catch (IOException e) {
            logger.log(Level.SEVERE, "Failed to save " + target.getFileName(), e);
        }
    }
}
