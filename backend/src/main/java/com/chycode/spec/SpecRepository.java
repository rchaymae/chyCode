package com.chycode.spec;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SpecRepository extends JpaRepository<Spec, Long> {

    List<Spec> findByProjectId(String projectId);

    Optional<Spec> findByProjectIdAndKind(String projectId, SpecKind kind);

    void deleteByProjectIdAndKind(String projectId, SpecKind kind);

    void deleteByProjectId(String projectId);
}
