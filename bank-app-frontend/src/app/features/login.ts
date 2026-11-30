import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { BankApi } from '../core/bank-api';

@Component({
  standalone: true, imports: [FormsModule, RouterLink], templateUrl: './login.html'
})
export class LoginComponent {
  readonly api = inject(BankApi);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  readonly register = !!this.route.snapshot.data['register'];
  readonly busy = signal(false);
  readonly error = signal('');
  readonly showPassword = signal(false);
  readonly expired = this.route.snapshot.queryParamMap.has('expired');
  username = ''; email = ''; password = ''; repeatPassword = '';
  async submit(): Promise<void> {
    if(this.busy()) return;
    this.error.set('');
    if(this.register && this.password !== this.repeatPassword) { this.error.set('Your passwords do not match.'); return; }
    this.busy.set(true);
    try {
      if(this.register) await this.api.post('/auth/register', {username:this.username, email:this.email, password:this.password});
      await this.api.login(this.username, this.password);
      this.password = ''; this.repeatPassword = '';
      const allowed = ['dashboard','transactions','cards','loans','savings','products','support','security','notifications'].map(path => '/' + path);
      const requested = this.route.snapshot.queryParamMap.get('returnUrl') || '';
      await this.router.navigateByUrl(allowed.includes(requested) ? requested : '/dashboard');
    } catch(error) { this.error.set(error instanceof Error ? error.message : 'Please try again.'); }
    finally { this.busy.set(false); }
  }
}
