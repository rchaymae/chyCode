package com.chycode.project;

import com.chycode.workspace.PathGuard;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

/**
 * Fills the "demo" project (created by the first migration) with the same sample files the
 * frontend shows in sample mode, but only when its folder is empty.
 */
@Component
public class DemoProjectSeeder implements ApplicationRunner {

    static final String DEMO_ID = "demo";
    private static final String SOURCE = "demo-project/";
    private static final Logger log = LoggerFactory.getLogger(DemoProjectSeeder.class);

    private final PathGuard guard;
    private final ProjectRepository projects;
    private final boolean enabled;

    public DemoProjectSeeder(PathGuard guard, ProjectRepository projects,
                             @Value("${chycode.workspace.seed-demo:true}") boolean enabled) {
        this.guard = guard;
        this.projects = projects;
        this.enabled = enabled;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        if (!enabled || !projects.existsById(DEMO_ID)) return;
        Path root = guard.projectRoot(DEMO_ID);
        try (Stream<Path> existing = Files.list(root)) {
            if (existing.findAny().isPresent()) return;
        }
        Resource[] resources = new PathMatchingResourcePatternResolver().getResources("classpath*:" + SOURCE + "**/*");
        int copied = 0;
        for (Resource resource : resources) {
            if (!resource.isReadable()) continue; // folders
            String url = resource.getURL().toString();
            int at = url.lastIndexOf(SOURCE);
            if (at < 0) continue;
            Path target = guard.resolve(DEMO_ID, url.substring(at + SOURCE.length()));
            Files.createDirectories(target.getParent());
            try (InputStream in = resource.getInputStream()) {
                Files.copy(in, target);
            }
            copied++;
        }
        log.info("Seeded the demo project with {} sample files in {}", copied, root);
    }
}
