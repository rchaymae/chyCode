import { Injectable } from '@angular/core';
import { API_CONFIG } from '../config';
import { AgentEvent, AgentMode } from '../models';
import { MOCK_FILES } from '../mock/mock-data';

const sleep = (ms: number) => new Promise<void>(r => setTimeout(r, ms));

/**
 * Streams the agent's work for one user message.
 * Backend contract: POST /api/projects/{id}/chat/stream  ->  text/event-stream,
 * each `data:` line is one JSON AgentEvent (see models.ts).
 */
@Injectable({ providedIn: 'root' })
export class ChatService {
  async stream(message: string, mode: AgentMode, onEvent: (e: AgentEvent) => void, signal?: AbortSignal): Promise<void> {
    if (API_CONFIG.mock) return mode === 'team' ? this.mockTeam(message, onEvent, signal) : this.mockStream(message, onEvent, signal);
    return this.sseStream(message, mode, onEvent, signal);
  }

  private async sseStream(message: string, mode: AgentMode, onEvent: (e: AgentEvent) => void, signal?: AbortSignal): Promise<void> {
    const res = await fetch(`${API_CONFIG.baseUrl}/projects/${API_CONFIG.projectId}/chat/stream`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
      body: JSON.stringify({ message, mode }),
      signal,
    });
    if (!res.ok || !res.body) throw new Error(`Chat request failed (${res.status})`);

    const reader = res.body.getReader();
    const decoder = new TextDecoder();
    let buffer = '';
    for (;;) {
      const { value, done } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      const frames = buffer.split('\n\n');
      buffer = frames.pop() ?? '';
      for (const frame of frames) {
        const data = frame
          .split('\n')
          .filter(l => l.startsWith('data:'))
          .map(l => l.slice(5).trim())
          .join('');
        if (data) onEvent(JSON.parse(data) as AgentEvent);
      }
    }
  }

  /** Fake agent team (planner, coder, reviewer) for sample mode. */
  private async mockTeam(message: string, onEvent: (e: AgentEvent) => void, signal?: AbortSignal): Promise<void> {
    const guard = () => { if (signal?.aborted) throw new DOMException('Aborted', 'AbortError'); };
    const say = async (text: string) => {
      for (const word of text.split(/(\s+)/)) { guard(); onEvent({ type: 'token', text: word }); await sleep(18); }
    };
    const step = async (id: string, tool: string, summary: string, output: string, ms = 400) => {
      onEvent({ type: 'tool_call', id, tool, summary });
      await sleep(ms); guard();
      onEvent({ type: 'tool_result', id, ok: true, output });
    };

    onEvent({ type: 'tool_call', id: 't1', tool: 'agent', summary: 'Planner is working' });
    await step('t2', 'read_file', 'Read src/todo.service.ts', '24 lines');
    await say('Planner: TodoService needs a complete(id) method. Handing the plan to the coder.');
    await step('t3', 'handoff', 'Planner hands off to Coder', '1. Add complete(id) to TodoService', 200);
    onEvent({ type: 'tool_result', id: 't1', ok: true, output: 'Done' });

    onEvent({ type: 'tool_call', id: 't4', tool: 'agent', summary: 'Coder is working' });
    onEvent({ type: 'tool_call', id: 't5', tool: 'write_file', summary: 'Edit src/todo.service.ts' });
    await sleep(500); guard();
    const before = MOCK_FILES['src/todo.service.ts'];
    const after = before.replace('  list(): Todo[] {', `  complete(id: number): void {
    const todo = this.items.find(t => t.id === id);
    if (todo) todo.done = true;
  }

  list(): Todo[] {`);
    onEvent({ type: 'change', change: { id: 't-c1', path: 'src/todo.service.ts', before, after, status: 'pending' } });
    onEvent({ type: 'tool_result', id: 't5', ok: true, output: 'Waiting for your review' });
    await say('\n\nCoder: Added complete(id). Sending it to the reviewer.');
    await step('t6', 'handoff', 'Coder hands off to Reviewer', 'Changed src/todo.service.ts', 200);
    onEvent({ type: 'tool_result', id: 't4', ok: true, output: 'Done' });

    onEvent({ type: 'tool_call', id: 't7', tool: 'agent', summary: 'Reviewer is working' });
    await say(`\n\nReviewer: The change does what you asked ("${message.slice(0, 60)}"). Review the diff and accept it to apply it.`);
    onEvent({ type: 'tool_result', id: 't7', ok: true, output: 'Done' });
    onEvent({ type: 'done' });
  }

  /** Fake agent so the UI can be explored without the backend. */
  private async mockStream(message: string, onEvent: (e: AgentEvent) => void, signal?: AbortSignal): Promise<void> {
    const guard = () => { if (signal?.aborted) throw new DOMException('Aborted', 'AbortError'); };
    const say = async (text: string) => {
      for (const word of text.split(/(\s+)/)) { guard(); onEvent({ type: 'token', text: word }); await sleep(18); }
    };

    const skill = /^\/([a-z0-9-]+)/.exec(message.trim())?.[1];
    if (skill) {
      onEvent({ type: 'tool_call', id: 's0', tool: 'use_skill', summary: `Use skill ${skill}` });
      await sleep(300); guard();
      onEvent({ type: 'tool_result', id: 's0', ok: true, output: 'Loaded its instructions' });
    }

    await say('Let me look at the current service first. ');
    onEvent({ type: 'tool_call', id: 's1', tool: 'read_file', summary: 'Read src/todo.service.ts' });
    await sleep(500); guard();
    onEvent({ type: 'tool_result', id: 's1', ok: true, output: '24 lines' });

    onEvent({ type: 'tool_call', id: 's2', tool: 'write_file', summary: 'Edit src/todo.service.ts' });
    await sleep(600); guard();

    const before = MOCK_FILES['src/todo.service.ts'];
    const after = before.replace(
      '  list(): Todo[] {',
      `  complete(id: number): void {
    const todo = this.items.find(t => t.id === id);
    if (todo) todo.done = true;
  }

  list(): Todo[] {`,
    );
    onEvent({ type: 'change', change: { id: 'c1', path: 'src/todo.service.ts', before, after, status: 'pending' } });
    onEvent({ type: 'tool_result', id: 's2', ok: true, output: 'Waiting for your review' });

    await say(`I added a complete(id) method to TodoService for "${message.slice(0, 60)}". Review the change and accept it to apply it.`);
    onEvent({ type: 'done' });
  }
}
