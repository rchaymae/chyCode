package com.chycode.llm;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LlmSettingsRepository extends JpaRepository<LlmSettings, Integer> {

    default Optional<LlmSettings> current() {
        return findById(LlmSettings.SINGLETON_ID);
    }
}
