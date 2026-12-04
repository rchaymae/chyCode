package com.chycode.team;

import com.chycode.team.ToolGateway.CallResult;
import com.chycode.team.ToolGateway.ToolSpec;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Called back by the agents service during a team run. Only callers holding the token this backend
 * handed to the agents service for the run get in, so the tools are not open to anyone else.
 */
@RestController
@RequestMapping("/api/projects/{projectId}/agent/tools")
public class TeamToolController {

    public static final String TOKEN_HEADER = "X-Chycode-Team-Token";

    private final ToolGateway gateway;
    private final TeamAgentService team;

    public TeamToolController(ToolGateway gateway, TeamAgentService team) {
        this.gateway = gateway;
        this.team = team;
    }

    @GetMapping
    public List<ToolSpec> specs(@RequestHeader(name = TOKEN_HEADER, required = false) String token) {
        check(token);
        return gateway.specs();
    }

    @PostMapping("/{name}")
    public CallResult call(@PathVariable String projectId, @PathVariable String name,
                           @RequestHeader(name = TOKEN_HEADER, required = false) String token,
                           @RequestBody(required = false) String arguments) {
        check(token);
        return gateway.call(projectId, name, arguments);
    }

    private void check(String token) {
        if (!team.isValidToken(token)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not a team run");
    }
}
