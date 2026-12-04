package com.chycode.chat;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.chycode.agent.AgentEvent;
import com.chycode.agent.AgentEvent.ProposedChange;
import com.chycode.agent.AgentService;
import com.chycode.team.TeamAgentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import reactor.core.publisher.Flux;
import tools.jackson.databind.json.JsonMapper;

class ChatControllerTest {

    AgentService agent = mock(AgentService.class);
    TeamAgentService team = mock(TeamAgentService.class);
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new ChatController(agent, team, JsonMapper.builder().build())).build();
    }

    @Test
    void streamsEachEventAsOneJsonDataLine() throws Exception {
        when(agent.stream("demo", "add a flag")).thenReturn(Flux.just(
                new AgentEvent.Token("Let me look "),
                new AgentEvent.ToolCall("s1", "read_file", "Read src/a.ts"),
                new AgentEvent.ToolResult("s1", true, "24 lines"),
                new AgentEvent.Change(ProposedChange.pending("c1", "src/a.ts", "a\n", "b\n")),
                new AgentEvent.Error("oops"),
                new AgentEvent.Done()));

        MvcResult started = mvc.perform(post("/api/projects/demo/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .content("{\"message\":\"add a flag\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        mvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andExpect(content().string("""
                        data:{"type":"token","text":"Let me look "}

                        data:{"type":"tool_call","id":"s1","tool":"read_file","summary":"Read src/a.ts"}

                        data:{"type":"tool_result","id":"s1","ok":true,"output":"24 lines"}

                        data:{"type":"change","change":{"id":"c1","path":"src/a.ts","before":"a\\n","after":"b\\n","status":"pending"}}

                        data:{"type":"error","message":"oops"}

                        data:{"type":"done"}

                        """));
    }

    @Test
    void teamModeStreamsTheAgentTeam() throws Exception {
        when(team.stream("demo", "add a flag")).thenReturn(Flux.just("{\"type\":\"token\",\"text\":\"Planner: ok\"}", "{\"type\":\"done\"}"));

        MvcResult started = mvc.perform(post("/api/projects/demo/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"add a flag\",\"mode\":\"team\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        mvc.perform(asyncDispatch(started))
                .andExpect(content().string("""
                        data:{"type":"token","text":"Planner: ok"}

                        data:{"type":"done"}

                        """));
        verifyNoInteractions(agent);
    }

    @Test
    void rejectsAnEmptyMessage() throws Exception {
        mvc.perform(post("/api/projects/demo/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"  \"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(agent);
    }
}
