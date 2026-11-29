const runtimeConfig = (window as Window & { bankAppConfig?: { apiUrl?: string } }).bankAppConfig;

export const environment = {
  production: true,
  apiUrl: (runtimeConfig?.apiUrl || '').replace(/\/+$/, '')
};
