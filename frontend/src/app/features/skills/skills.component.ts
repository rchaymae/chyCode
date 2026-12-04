import { ChangeDetectionStrategy, Component, OnInit, inject, output, signal } from '@angular/core';
import { SkillService } from '../../core/api/skill.service';
import { Skill } from '../../core/models';

@Component({
  selector: 'chy-skills',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './skills.component.html',
  styleUrl: './skills.component.scss',
})
export class SkillsComponent implements OnInit {
  private readonly api = inject(SkillService);

  /** Puts /name in the chat box. */
  readonly useSkill = output<string>();
  /** Sends a prompt to the agent. */
  readonly askAgent = output<string>();

  protected readonly skills = signal<Skill[]>([]);
  protected readonly error = signal('');

  async ngOnInit(): Promise<void> {
    try {
      this.skills.set(await this.api.list());
    } catch {
      this.error.set('Could not load skills from the backend.');
    }
  }

  protected createWithAgent(): void {
    this.askAgent.emit('/create-skill Help me create a new skill for this project.');
  }
}
