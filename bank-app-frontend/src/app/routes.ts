import { inject } from '@angular/core';
import { CanActivateFn, Router, Routes } from '@angular/router';
import { BankApi } from './core/bank-api';
import { LoginComponent } from './features/login';
import { WorkspaceComponent } from './features/workspace';

const authenticated: CanActivateFn = async (_route, state) => {
  const api = inject(BankApi), router = inject(Router);
  await api.restore();
  return api.user() ? true : router.createUrlTree(['/login'], {queryParams: {returnUrl: state.url}});
};
export const sections = ['dashboard','transactions','cards','loans','savings','products','support','security','notifications'] as const;
export const safeReturn = (value: string|null): string => sections.some(section => value === '/' + section) ? value! : '/dashboard';
export const routes: Routes = [
  {path: 'login', component: LoginComponent},
  {path: 'register', component: LoginComponent, data: {register: true}},
  ...sections.map(section => ({path: section, component: WorkspaceComponent, canActivate: [authenticated], data: {section}})),
  {path: '', pathMatch: 'full', redirectTo: 'dashboard'},
  {path: '**', redirectTo: 'dashboard'}
];
