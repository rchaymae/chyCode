package com.chycode.skill;

import com.chycode.skill.SkillService.SkillDetail;
import com.chycode.skill.SkillService.SkillInfo;
import java.io.IOException;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/projects/{projectId}/skills")
public class SkillController {

    private final SkillService skills;

    public SkillController(SkillService skills) {
        this.skills = skills;
    }

    @GetMapping
    public List<SkillInfo> all(@PathVariable String projectId) {
        return skills.list(projectId);
    }

    @GetMapping("/{name}")
    public SkillDetail get(@PathVariable String projectId, @PathVariable String name) throws IOException {
        return skills.get(projectId, name);
    }
}
