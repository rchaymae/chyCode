package com.chycode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.chycode.llm.ApiKeyEncryptor;
import com.chycode.llm.LlmSettingsRepository;
import com.chycode.llm.LlmSettingsService;
import com.chycode.llm.Provider;
import com.chycode.workspace.FileService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** The REST API the frontend uses, end to end on H2 and a temporary workspace. */
@SpringBootTest
@ActiveProfiles("test")
class ApiIntegrationTest {

    @Autowired
    WebApplicationContext context;
    @Autowired
    FileService files;
    @Autowired
    ChatMemory memory;
    @Autowired
    LlmSettingsRepository settingsRepository;
    @Autowired
    ApiKeyEncryptor encryptor;
    @Autowired
    LlmSettingsService settings;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void demoProjectExistsAndIsSeededWithSampleFiles() throws Exception {
        mvc.perform(get("/api/projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("demo"));
        mvc.perform(get("/api/projects/demo/files/tree"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("src"))
                .andExpect(jsonPath("$[0].children[1].path").value("src/todo.service.ts"));
        mvc.perform(get("/api/projects/demo/files").param("path", "src/todo.service.ts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value(org.hamcrest.Matchers.containsString("class TodoService")));
    }

    @Test
    void createsRenamesAndDeletesProjects() throws Exception {
        mvc.perform(post("/api/projects").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"My Todo App!\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("my-todo-app"))
                .andExpect(jsonPath("$.name").value("My Todo App!"));
        mvc.perform(post("/api/projects").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"My Todo App\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("my-todo-app-2"));
        mvc.perform(post("/api/projects").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"id\":\"my-todo-app\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/projects").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("name must not be blank"));

        mvc.perform(patch("/api/projects/my-todo-app").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Todos\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Todos"));

        mvc.perform(delete("/api/projects/my-todo-app-2")).andExpect(status().isNoContent());
        mvc.perform(get("/api/projects/my-todo-app-2")).andExpect(status().isNotFound());
        mvc.perform(get("/api/projects")).andExpect(jsonPath("$[*].id", not(hasItem("my-todo-app-2"))));
    }

    @Test
    void listsSkillsAndShowsOne() throws Exception {
        mvc.perform(get("/api/projects/{id}/skills", "demo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'code-review')].source").value("builtin"));
        mvc.perform(get("/api/projects/{id}/skills/{name}", "demo", "code-review"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.files[0]").value("checklist.md"));
        mvc.perform(get("/api/projects/{id}/skills/{name}", "demo", "nope"))
                .andExpect(status().isNotFound());
    }

    @Test
    void teamToolsNeedTheRunToken() throws Exception {
        mvc.perform(get("/api/projects/{id}/agent/tools", "demo")).andExpect(status().isForbidden());
        mvc.perform(post("/api/projects/{id}/agent/tools/read_file", "demo")
                        .header("X-Chycode-Team-Token", "guess")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"path\":\"README.md\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void specsAreSavedAsFilesAndEditsUndoApproval() throws Exception {
        String project = "specs-test";
        mvc.perform(get("/api/projects/{id}/specs", project))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].kind").value("requirements"))
                .andExpect(jsonPath("$[0].content").value(""))
                .andExpect(jsonPath("$[0].approved").value(false));

        mvc.perform(post("/api/projects/{id}/specs/requirements/approve", project))
                .andExpect(status().isBadRequest());

        mvc.perform(put("/api/projects/{id}/specs/requirements", project)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"# Requirements\\n\"}"))
                .andExpect(status().isNoContent());
        assertThat(files.read(project, ".chycode/specs/requirements.md")).isEqualTo("# Requirements\n");

        mvc.perform(post("/api/projects/{id}/specs/requirements/approve", project)).andExpect(status().isNoContent());
        mvc.perform(get("/api/projects/{id}/specs", project))
                .andExpect(jsonPath("$[0].approved").value(true))
                .andExpect(jsonPath("$[1].approved").value(false));

        // Saving the same text keeps the approval.
        mvc.perform(put("/api/projects/{id}/specs/requirements", project)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"# Requirements\\n\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/projects/{id}/specs/requirements", project)).andExpect(jsonPath("$.approved").value(true));

        // An edit made outside the specs page (the agent's change accepted in the editor) undoes it.
        mvc.perform(put("/api/projects/{id}/files", project).param("path", ".chycode/specs/requirements.md")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"# Requirements v2\\n\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/projects/{id}/specs/requirements", project))
                .andExpect(jsonPath("$.content").value("# Requirements v2\n"))
                .andExpect(jsonPath("$.approved").value(false));

        mvc.perform(get("/api/projects/{id}/specs/nope", project)).andExpect(status().isBadRequest());
    }

    @Test
    void llmSettingsKeepTheKeyEncryptedAndNeverReturnIt() throws Exception {
        mvc.perform(get("/api/llm-settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("ollama"));

        mvc.perform(put("/api/llm-settings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"openai\",\"baseUrl\":\"https://api.openai.com\",\"model\":\"gpt-4o\",\"apiKey\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("openai needs an API key"));

        mvc.perform(put("/api/llm-settings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"openai\",\"baseUrl\":\"https://api.openai.com\",\"model\":\"gpt-4o\",\"apiKey\":\"sk-secret\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("openai"))
                .andExpect(jsonPath("$.baseUrl").value("https://api.openai.com/v1"))
                .andExpect(jsonPath("$.apiKey").value(""))
                .andExpect(jsonPath("$.hasApiKey").value(true));

        String stored = settingsRepository.current().orElseThrow().getApiKeyEncrypted();
        assertThat(stored).doesNotContain("sk-secret");
        assertThat(encryptor.decrypt(stored)).isEqualTo("sk-secret");

        // The UI sends an empty key after a reload: the stored key stays.
        mvc.perform(put("/api/llm-settings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"openai\",\"baseUrl\":\"\",\"model\":\"gpt-4.1\",\"apiKey\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model").value("gpt-4.1"))
                .andExpect(jsonPath("$.hasApiKey").value(true));
        assertThat(settings.resolved().orElseThrow().apiKey()).isEqualTo("sk-secret");

        mvc.perform(put("/api/llm-settings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"ollama\",\"baseUrl\":\"http://localhost:11434\",\"model\":\"llama3.1\",\"apiKey\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasApiKey").value(false));
        assertThat(settings.resolved().orElseThrow().provider()).isEqualTo(Provider.OLLAMA);

        // Bedrock: the address field is the AWS region, and nothing secret is ever stored.
        mvc.perform(put("/api/llm-settings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"bedrock\",\"baseUrl\":\"eu-west-3\",\"model\":\"global.anthropic.claude-opus-5-5\",\"apiKey\":\"AKIA-should-not-be-kept\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("bedrock"))
                .andExpect(jsonPath("$.baseUrl").value("eu-west-3"))
                .andExpect(jsonPath("$.hasApiKey").value(false));
        assertThat(settingsRepository.current().orElseThrow().getApiKeyEncrypted()).isNull();
        mvc.perform(put("/api/llm-settings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"bedrock\",\"baseUrl\":\"https://example.com\",\"model\":\"x\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(put("/api/llm-settings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"gemini\",\"model\":\"x\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void chatHistoryIsStoredAndCanBeCleared() throws Exception {
        memory.add("history-test", List.of(new UserMessage("add a flag"), new AssistantMessage("Done, review the diff.")));

        mvc.perform(get("/api/projects/history-test/chat/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].role").value("user"))
                .andExpect(jsonPath("$[1].text").value("Done, review the diff."));
        assertThat(memory.get("history-test")).hasSize(2);

        mvc.perform(delete("/api/projects/history-test/chat/history")).andExpect(status().isNoContent());
        mvc.perform(get("/api/projects/history-test/chat/history")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void allowsTheAngularDevServerOrigin() throws Exception {
        mvc.perform(options("/api/projects")
                        .header(HttpHeaders.ORIGIN, "http://localhost:4200")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PUT"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:4200"));
        mvc.perform(options("/api/projects")
                        .header(HttpHeaders.ORIGIN, "https://evil.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PUT"))
                .andExpect(status().isForbidden());
    }

    @Test
    void authIsOffByDefault() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isOk()).andExpect(jsonPath("$.authenticated").value(false));
    }
}
