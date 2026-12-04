import { Injectable, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
import { API_CONFIG } from '../config';
import { LlmSettings, Provider } from '../models';

const KEY = 'chycode.llm';

// For Bedrock, baseUrl holds the AWS region: the backend signs requests with the AWS credentials of the
// machine it runs on (env vars, ~/.aws profile or SSO), so no key is ever typed here or stored.
export const PROVIDER_DEFAULTS: Record<Provider, { label: string; baseUrl: string; model: string; needsKey: boolean }> = {
  ollama: { label: 'Ollama (local)', baseUrl: 'http://localhost:11434', model: 'llama3.1', needsKey: false },
  openai: { label: 'OpenAI', baseUrl: 'https://api.openai.com', model: 'gpt-4o', needsKey: true },
  anthropic: { label: 'Anthropic', baseUrl: 'https://api.anthropic.com', model: 'claude-sonnet-4-5', needsKey: true },
  bedrock: { label: 'Amazon Bedrock', baseUrl: 'us-east-1', model: 'global.anthropic.claude-opus-5-5', needsKey: false },
};

@Injectable({ providedIn: 'root' })
export class SettingsStore {
  private readonly http = inject(HttpClient);

  readonly llm = signal<LlmSettings>(this.load());

  constructor() {
    // With the backend, its saved settings are the source of truth (the model the agent really uses).
    if (!API_CONFIG.mock) {
      firstValueFrom(this.http.get<LlmSettings>(`${API_CONFIG.baseUrl}/llm-settings`))
        .then(s => this.llm.set({ provider: s.provider, baseUrl: s.baseUrl, model: s.model, apiKey: '' }))
        .catch(() => { /* keep the local fallback */ });
    }
  }

  async save(value: LlmSettings): Promise<void> {
    this.llm.set(value);
    try {
      // The API key is kept in the browser only in mock mode; with the backend it is stored encrypted server-side.
      localStorage.setItem(KEY, JSON.stringify(API_CONFIG.mock ? value : { ...value, apiKey: '' }));
    } catch { /* storage unavailable */ }
    if (!API_CONFIG.mock) {
      await firstValueFrom(this.http.put<void>(`${API_CONFIG.baseUrl}/llm-settings`, value));
    }
  }

  private load(): LlmSettings {
    const d = PROVIDER_DEFAULTS.ollama;
    const fallback: LlmSettings = { provider: 'ollama', baseUrl: d.baseUrl, model: d.model, apiKey: '' };
    try {
      const raw = localStorage.getItem(KEY);
      return raw ? { ...fallback, ...JSON.parse(raw) } : fallback;
    } catch {
      return fallback;
    }
  }
}
