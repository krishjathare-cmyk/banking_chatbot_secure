import { Component, effect, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { BankApi } from './core/bank-api';
import { Confirm } from './core/confirm';

@Component({
  selector: 'app-root', standalone: true, imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app.component.html'
})
export class AppComponent {
  readonly api = inject(BankApi);
  readonly confirm = inject(Confirm);
  readonly menuOpen = signal(false);
  readonly navigation = [
    {label: 'YOUR MONEY', links: [{path:'dashboard',label:'Overview',icon:'◈'},{path:'transactions',label:'Transactions',icon:'⇄'},{path:'cards',label:'Cards',icon:'▤'}]},
    {label: 'PLAN AHEAD', links: [{path:'loans',label:'Loans',icon:'↗'},{path:'savings',label:'Savings',icon:'◉'},{path:'products',label:'Explore products',icon:'✧'}]},
    {label: 'HERE TO HELP', links: [{path:'support',label:'Support',icon:'☷'},{path:'notifications',label:'Notifications',icon:'◌'},{path:'security',label:'Security & activity',icon:'◇'}]}
  ];
  private previousFocus: HTMLElement|null = null;
  constructor() {
    void this.api.restore();
    effect(() => {
      if(this.confirm.pending()) {
        this.previousFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null;
        queueMicrotask(() => document.querySelector<HTMLElement>('.confirmation-modal')?.focus());
      } else if(this.previousFocus?.isConnected) this.previousFocus.focus();
    });
  }
  trapFocus(event: Event): void {
    if(!(event instanceof KeyboardEvent)) return;
    const dialog = event.currentTarget as HTMLElement;
    const buttons = Array.from(dialog.querySelectorAll<HTMLButtonElement>('button:not([disabled])'));
    const first = buttons[0], last = buttons[buttons.length-1];
    if(!first || !last) { event.preventDefault(); dialog.focus(); return; }
    if(event.shiftKey && (document.activeElement === first || document.activeElement === dialog)) { event.preventDefault(); last.focus(); }
    else if(!event.shiftKey && document.activeElement === last) { event.preventDefault(); first.focus(); }
  }
  async logout(): Promise<void> {
    try { await this.api.logout(); }
    catch (error) { this.confirm.notify(error instanceof Error ? error.message : 'Please retry signing out.'); }
  }
}
