package com.chycode.llm;

import com.chycode.llm.LlmSettingsService.SettingsView;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/llm-settings")
public class LlmSettingsController {

    private final LlmSettingsService settings;

    public LlmSettingsController(LlmSettingsService settings) {
        this.settings = settings;
    }

    public record SettingsRequest(String provider, String baseUrl, String model, String apiKey) {
    }

    @GetMapping
    public SettingsView get() {
        return settings.view();
    }

    @PutMapping
    public SettingsView save(@RequestBody SettingsRequest body) {
        return settings.save(body.provider(), body.baseUrl(), body.model(), body.apiKey());
    }
}
