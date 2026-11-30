import { Component, DestroyRef, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { BankApi, Card, CardActivity, Dashboard, Deposit, Loan, LoanQuote, Notice, Product, Schedule, Ticket, Transaction, Audit } from '../core/bank-api';
import { Confirm } from '../core/confirm';

@Component({standalone: true, imports: [CommonModule, FormsModule, RouterLink], templateUrl: './workspace.html'})
export class WorkspaceComponent {
  readonly api = inject(BankApi);
  readonly confirm = inject(Confirm);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  readonly section = signal('dashboard');
  readonly loading = signal(true);
  readonly error = signal('');
  readonly dashboard = signal<Dashboard|null>(null);
  readonly cards = signal<Card[]>([]);
  readonly transactions = signal<Transaction[]>([]);
  readonly products = signal<Product[]>([]);
  readonly loans = signal<Loan[]>([]);
  readonly deposits = signal<Deposit[]>([]);
  readonly tickets = signal<Ticket[]>([]);
  readonly notices = signal<Notice[]>([]);
  readonly audit = signal<Audit[]>([]);
  readonly selectedCard = signal<Card|null>(null);
  readonly cardActivity = signal<CardActivity[]>([]);
  readonly quote = signal<LoanQuote|null>(null);
  readonly schedule = signal<Schedule|null>(null);
  readonly quoteBusy = signal(false);
  readonly today = new Date();
  readonly titles: Record<string,string> = {dashboard:'A little clarity for your day.',transactions:'Every move, in one place.',cards:'Your cards. Your control.',loans:'Make room for your next chapter.',savings:'Give your plans a place to grow.',products:'Find your next possibility.',support:'A little help goes a long way.',security:'Your account, under your control.',notifications:'You’re all caught up here.'};
  transferTo: number|null = null; transferAmount: number|null = null; transferDescription = '';
  merchant = 'Demo · Market Street Grocer'; purchaseAmount: number|null = null; paymentAmount: number|null = null; cardSpendingLimit: number|null = null;
  loanProduct = 'PERSONAL_FLEX'; loanAmount = 2500; loanMonths = 12; monthlyIncome = 4000; loanPurpose = '';
  savingsProduct = 'TERM_6'; savingsAmount = 1000;
  ticketCategory = 'GENERAL'; ticketSubject = ''; ticketMessage = '';
  currentPassword = ''; newPassword = ''; repeatedPassword = '';
  search = ''; direction = 'ALL'; transactionOffset = 0;
  private generation = 0;
  constructor() {
    this.route.data.pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe(data => { this.section.set(data['section'] || 'dashboard'); void this.load(); });
  }
  async load(): Promise<void> {
    const generation = ++this.generation;
    this.loading.set(true); this.error.set('');
    try {
      const summary = await this.api.get<Dashboard>('/dashboard');
      if(generation !== this.generation) return;
      this.dashboard.set(summary);
      switch(this.section()) {
        case 'dashboard': this.cards.set(await this.api.get<Card[]>('/cards')); break;
        case 'transactions': this.transactions.set(await this.api.get<Transaction[]>('/transactions?limit=50&offset=' + this.transactionOffset)); break;
        case 'cards': {
          const cards = await this.api.get<Card[]>('/cards'); this.cards.set(cards);
          const selected = cards.find(card => card.id === this.selectedCard()?.id) || cards[0] || null;
          this.selectedCard.set(selected);
          if(selected) { this.cardSpendingLimit = selected.spendingLimit; this.cardActivity.set(await this.api.get<CardActivity[]>('/cards/' + selected.id + '/activity')); }
          break;
        }
        case 'loans': { const [loans,products] = await Promise.all([this.api.get<Loan[]>('/loans'),this.api.get<Product[]>('/products')]); this.loans.set(loans); this.products.set(products); break; }
        case 'savings': { const [deposits,products] = await Promise.all([this.api.get<Deposit[]>('/deposits'),this.api.get<Product[]>('/products')]); this.deposits.set(deposits); this.products.set(products); break; }
        case 'products': this.products.set(await this.api.get<Product[]>('/products')); break;
        case 'support': this.tickets.set(await this.api.get<Ticket[]>('/support/tickets')); break;
        case 'notifications': this.notices.set(await this.api.get<Notice[]>('/notifications/me')); break;
        case 'security': this.audit.set(await this.api.get<Audit[]>('/audit')); break;
      }
    } catch(error) { this.error.set(error instanceof Error ? error.message : 'Please retry loading your account.'); }
    finally { if(generation === this.generation) this.loading.set(false); }
  }
  filteredTransactions(): Transaction[] {
    const search = this.search.toLowerCase();
    return this.transactions().filter(t => (this.direction === 'ALL' || t.direction === this.direction) && (t.description || '').toLowerCase().includes(search));
  }
  hasCard(type: string): boolean { return this.cards().some(card => card.type === type); }
  productName(code: string): string { return this.products().find(product => product.code === code)?.name || code.replace(/_/g, ' '); }
  productsOf(category: string): Product[] { return this.products().filter(product => product.category === category); }
  async chooseCard(card: Card): Promise<void> {
    this.selectedCard.set(card); this.cardSpendingLimit = card.spendingLimit; this.error.set('');
    try { this.cardActivity.set(await this.api.get<CardActivity[]>('/cards/' + card.id + '/activity')); }
    catch(error) { this.error.set(error instanceof Error ? error.message : 'Could not load card activity.'); }
  }
  action(title: string, detail: string, method: string, path: string, body: unknown): void {
    this.confirm.ask(title, detail, async key => { await this.api.mutate(method, path, body, key); await this.load(); });
  }
  transfer(): void {
    const from = this.api.user()!.accountId;
    this.action('Send this transfer?', 'Move USD ' + this.transferAmount + ' from account ' + from + ' to account ' + this.transferTo + '. Reference: ' + this.transferDescription,
      'POST','/transactions/transfer',{fromAccountId:from,toAccountId:this.transferTo,amount:this.transferAmount,description:this.transferDescription,confirmed:true});
  }
  setupDemo(): void {
    this.action('Load your sample cards?', 'This creates any missing debit and credit cards and adds USD 135.50 in fictional credit purchases. Your cash balance stays the same.',
      'POST','/demo/portfolio',{confirmed:true});
  }
  issueCard(type: string): void { this.action('Issue a simulated ' + type.toLowerCase() + ' card?', 'One card of each type is available. Card numbers are fictional and only four digits are stored.','POST','/cards',{type,confirmed:true}); }
  toggleCard(card: Card): void {
    const status = card.status === 'ACTIVE' ? 'FROZEN' : 'ACTIVE';
    this.action(status === 'FROZEN' ? 'Freeze this card?' : 'Unfreeze this card?', 'Card ending ' + card.lastFour + ' will be ' + status.toLowerCase() + '.','PATCH','/cards/'+card.id+'/status',{status,confirmed:true});
  }
  purchase(card: Card): void {
    this.action('Simulate this purchase?', 'Charge USD ' + this.purchaseAmount + ' at ' + this.merchant + ' to your ' + card.type.toLowerCase() + ' card. Debit purchases reduce cash; credit purchases increase debt.',
      'POST','/cards/'+card.id+'/simulate-purchase',{merchant:this.merchant,amount:this.purchaseAmount,confirmed:true});
  }
  payCard(card: Card): void { this.action('Pay your credit card?', 'Pay USD ' + this.paymentAmount + ' from your cash account toward card ending ' + card.lastFour + '.','POST','/cards/'+card.id+'/payments',{amount:this.paymentAmount,confirmed:true}); }
  changeLimit(card: Card): void { this.action('Update the daily spending limit?', 'Set the limit for card ending ' + card.lastFour + ' to USD ' + this.cardSpendingLimit + ' per UTC day.','PATCH','/cards/'+card.id+'/limit',{spendingLimit:this.cardSpendingLimit,confirmed:true}); }
  async getQuote(): Promise<void> {
    this.error.set(''); this.quoteBusy.set(true);
    try { this.quote.set(await this.api.post<LoanQuote>('/loans/quote',{productCode:this.loanProduct,amount:this.loanAmount,months:this.loanMonths})); }
    catch(error) { this.quote.set(null); this.error.set(error instanceof Error ? error.message : 'Could not calculate quote.'); }
    finally { this.quoteBusy.set(false); }
  }
  applyLoan(): void {
    this.action('Submit this loan application?', 'Apply for USD ' + this.loanAmount + ' over ' + this.loanMonths + ' months using declared monthly income of USD ' + this.monthlyIncome + '. This is a fictional application.',
      'POST','/loans',{productCode:this.loanProduct,amount:this.loanAmount,months:this.loanMonths,monthlyIncome:this.monthlyIncome,purpose:this.loanPurpose,confirmed:true});
  }
  reviewLoan(loan: Loan): void { this.action('Run the simulated review?', 'The demo applies published affordability rules. If approved, USD ' + loan.principal + ' is credited to your cash account and recorded as loan debt.','POST','/loans/'+loan.id+'/simulate-review',{confirmed:true}); }
  payLoan(loan: Loan): void { this.action('Pay the next instalment?', 'Debit the next scheduled instalment from your cash account, normally USD ' + loan.instalment + '. The last payment adjusts for rounding. Early instalments are allowed.','POST','/loans/'+loan.id+'/payments',{confirmed:true}); }
  async viewSchedule(loan: Loan): Promise<void> {
    try { this.schedule.set(await this.api.get<Schedule>('/loans/'+loan.id+'/schedule')); }
    catch(error) { this.error.set(error instanceof Error ? error.message : 'Could not load repayment schedule.'); }
  }
  openDeposit(): void { this.action('Open this savings deposit?', 'Move USD ' + this.savingsAmount + ' from your cash account to ' + this.productName(this.savingsProduct) + '. Early closure forfeits projected interest.','POST','/deposits',{productCode:this.savingsProduct,amount:this.savingsAmount,confirmed:true}); }
  closeDeposit(deposit: Deposit): void { this.action('Close this savings deposit?', 'Return this USD ' + deposit.principal + ' deposit to your cash account. Projected interest is paid only at or after maturity on ' + deposit.maturityDate + '.','POST','/deposits/'+deposit.id+'/close',{confirmed:true}); }
  openTicket(): void { this.action('Send this support request?', this.ticketSubject + ' · Category: ' + this.ticketCategory + '. Requests remain open until you close them; no external support team is contacted.','POST','/support/tickets',{category:this.ticketCategory,subject:this.ticketSubject,message:this.ticketMessage}); }
  closeTicket(ticket: Ticket): void { this.action('Close this support request?', ticket.subject,'POST','/support/tickets/'+ticket.id+'/close',{confirmed:true}); }
  readNotice(notice: Notice): void { this.action('Mark this notification as read?', notice.subject,'PUT','/notifications/'+notice.id+'/read',{}); }
  changePassword(): void {
    if(this.newPassword !== this.repeatedPassword) { this.error.set('Your new passwords do not match.'); return; }
    this.confirm.ask('Change your password?', 'All active sessions will end. You will need to sign in again.', async _key => {
      await this.api.post('/auth/password',{currentPassword:this.currentPassword,newPassword:this.newPassword});
      this.currentPassword=''; this.newPassword=''; this.repeatedPassword=''; this.api.clear();
      await this.router.navigate(['/login']);
    });
  }
  async pageTransactions(direction: number): Promise<void> { this.transactionOffset = Math.max(0, this.transactionOffset + direction*50); await this.load(); }
}
