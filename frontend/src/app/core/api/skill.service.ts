import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
import { API_CONFIG } from '../config';
import { Skill } from '../models';
import { MOCK_SKILLS } from '../mock/mock-data';

@Injectable({ providedIn: 'root' })
export class SkillService {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_CONFIG.baseUrl}/projects/${API_CONFIG.projectId}/skills`;

  async list(): Promise<Skill[]> {
    if (API_CONFIG.mock) return structuredClone(MOCK_SKILLS);
    return firstValueFrom(this.http.get<Skill[]>(this.base));
  }
}
