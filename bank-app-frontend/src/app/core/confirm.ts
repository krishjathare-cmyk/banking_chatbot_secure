import { Injectable, signal } from '@angular/core';

interface PendingAction { title: string; detail: string; key: string; perform: (key: string) => Promise<unknown>; }
@Injectable({providedIn: 'root'})
export class Confirm {
  readonly pending = signal<PendingAction|null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly toast = signal('');
  private timer?: ReturnType<typeof setTimeout>;
  ask(title: string, detail: string, perform: (key: string) => Promise<unknown>): void {
    this.error.set(''); this.pending.set({title, detail, perform, key: crypto.randomUUID()});
  }
  cancel(): void { if (!this.busy()) { this.pending.set(null); this.error.set(''); } }
  async run(): Promise<void> {
    const action = this.pending(); if (!action || this.busy()) return;
    this.busy.set(true); this.error.set('');
    try {
      await action.perform(action.key);
      this.pending.set(null); this.notify('Your request was completed.');
    } catch (error) { this.error.set(error instanceof Error ? error.message : 'Something went wrong. Retry the same request.'); }
    finally { this.busy.set(false); }
  }
  notify(message: string): void {
    this.toast.set(message); clearTimeout(this.timer);
    this.timer = setTimeout(() => this.toast.set(''), 6000);
  }
}
