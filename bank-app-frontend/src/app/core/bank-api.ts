import { Injectable, signal } from '@angular/core';
import { Router } from '@angular/router';

export interface User { id: number; username: string; email: string; role: string; accountId: number; }
export interface Account { id: number; accountHolderName: string; balance: number; currency: string; displayNumber: string; }
export interface Transaction { id: number; amount: number; timestamp: string; description: string; status: string; direction: 'IN'|'OUT'; fromAccountId: number|null; toAccountId: number|null; }
export interface Dashboard { account: Account; savingsBalance: number; creditOutstanding: number; loanOutstanding: number; monthlyIncoming: number; monthlyOutgoing: number; recentTransactions: Transaction[]; demoPortfolioReady: boolean; demoEnabled: boolean; }
export interface Card { id: string; type: 'DEBIT'|'CREDIT'; status: string; lastFour: string; expiry: string; spendingLimit: number; creditLimit: number; outstanding: number; }
export interface CardActivity { id: number; merchant: string; kind: string; amount: number; createdAt: string; }
export interface Product { code: string; category: string; name: string; description: string; annualRate: number; minimumAmount: number; maximumAmount: number; minimumMonths: number; maximumMonths: number; terms: string; policyVersion: string; effectiveDate: string; }
export interface Loan { id: string; productCode: string; principal: number; instalment: number; remainingPrincipal: number; annualRate: number; months: number; paymentsMade: number; status: string; decisionReason: string|null; nextDueDate: string|null; purpose: string; }
export interface Deposit { id: string; productCode: string; principal: number; annualRate: number; projectedInterest: number; maturityDate: string; status: string; settlementAmount: number|null; }
export interface Ticket { id: string; category: string; subject: string; message: string; status: string; createdAt: string; }
export interface Audit { id: number; action: string; detail: string; createdAt: string; target: string; }
export interface Notice { id: number; subject: string; content: string; read: boolean; sentAt: string; }
export interface LoanQuote { monthlyPayment: number; estimatedTotal: number; annualRate: number; }
export interface Schedule { schedule: { number: number; amount: number; interest: number; principal: number; remainingPrincipal: number }[]; payments: { amount: number; interest: number; createdAt: string }[]; }

export class BankError extends Error {
  constructor(message: string, public status: number, public requestId = '') { super(message); }
}

@Injectable({ providedIn: 'root' })
export class BankApi {
  readonly user = signal<User|null>(null);
  readonly ready = signal(false);
  private token = ''; // Development proxy only; hosted sessions use an HttpOnly cookie.
  private restored: Promise<void>|null = null;
  private base = (window.bankAppConfig?.apiUrl || '').replace(/\/$/, '');
  constructor(private router: Router) {
    localStorage.removeItem('currentUser'); // Remove the inherited application's persisted password.
  }
  restore(): Promise<void> {
    if (!this.restored) this.restored = this.get<User>('/auth/me').then(user => this.user.set(user)).catch(() => this.user.set(null)).finally(() => this.ready.set(true));
    return this.restored;
  }
  async login(username: string, password: string): Promise<void> {
    const result = await this.post<{user: User; accessToken?: string}>('/auth/login', {username, password});
    this.token = result.accessToken || '';
    this.user.set(result.user); this.ready.set(true);
  }
  async logout(): Promise<void> {
    await this.post('/auth/logout', {});
    this.clear(); await this.router.navigate(['/login']);
  }
  clear(): void { this.token = ''; this.user.set(null); }
  get<T>(path: string): Promise<T> { return this.request<T>('GET', path); }
  post<T = unknown>(path: string, body: unknown): Promise<T> { return this.request<T>('POST', path, body); }
  mutate<T = unknown>(method: string, path: string, body: unknown, key: string): Promise<T> { return this.request<T>(method, path, body, key); }
  private async request<T>(method: string, path: string, body?: unknown, key?: string): Promise<T> {
    const headers: Record<string,string> = {Accept: 'application/json'};
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (this.token) headers['Authorization'] = 'Bearer ' + this.token;
    if (key) headers['Idempotency-Key'] = key;
    let response: Response;
    try { response = await fetch(this.base + '/api' + path, {method, headers, credentials: 'same-origin', signal: AbortSignal.timeout(45000), body: body === undefined ? undefined : JSON.stringify(body)}); }
    catch { throw new BankError('We could not reach the bank. Check your connection and retry.', 0); }
    const result = await response.json().catch(() => ({}));
    if (!response.ok) {
      if (response.status === 401 && path !== '/auth/login' && path !== '/auth/me') {
        this.clear();
        const destination = this.router.url.split('?')[0];
        void this.router.navigate(['/login'], {queryParams: {returnUrl: destination, expired: true}});
      }
      const fields = result.fields ? Object.entries(result.fields).map(([field, value]) => field + ': ' + value).join(' · ') : '';
      throw new BankError(fields || result.message || 'The request could not be completed.', response.status, response.headers.get('X-Request-ID') || '');
    }
    return result as T;
  }
}
