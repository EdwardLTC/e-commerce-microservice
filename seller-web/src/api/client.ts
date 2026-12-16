import type {
  AuthTokenResponse,
  InventoryResponse,
  ListWalletTransactionsResponse,
  ProductDetail,
  ProductSummary,
  UserProfile,
  WalletSummary,
} from '../types';

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? '/api';
const TOKEN_KEY = 'seller_web_tokens';

export class ApiError extends Error {
  status: number;
  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

export function getStoredTokens(): AuthTokenResponse | null {
  try {
    const raw = localStorage.getItem(TOKEN_KEY);
    return raw ? (JSON.parse(raw) as AuthTokenResponse) : null;
  } catch {
    return null;
  }
}

export function setStoredTokens(tokens: AuthTokenResponse | null): void {
  if (!tokens) {
    localStorage.removeItem(TOKEN_KEY);
  } else {
    localStorage.setItem(TOKEN_KEY, JSON.stringify(tokens));
  }
}

async function parseError(res: Response): Promise<string> {
  try {
    const data = (await res.json()) as { message?: string; error?: string; details?: string };
    return data.message || data.details || data.error || `HTTP ${res.status}`;
  } catch {
    return `HTTP ${res.status} ${res.statusText}`;
  }
}

let refreshPromise: Promise<AuthTokenResponse | null> | null = null;

async function refreshAccessToken(): Promise<AuthTokenResponse | null> {
  if (refreshPromise) return refreshPromise;
  const current = getStoredTokens();
  if (!current?.refresh_token) return null;

  refreshPromise = (async () => {
    try {
      const res = await fetch(`${API_BASE}/auth/refresh`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ refresh_token: current.refresh_token }),
      });
      if (!res.ok) {
        setStoredTokens(null);
        return null;
      }
      const next = (await res.json()) as AuthTokenResponse;
      setStoredTokens(next);
      return next;
    } catch {
      return null;
    } finally {
      refreshPromise = null;
    }
  })();

  return refreshPromise;
}

async function request<T>(path: string, init: RequestInit = {}, retry = true): Promise<T> {
  const tokens = getStoredTokens();
  const headers = new Headers(init.headers);
  if (!headers.has('Content-Type') && init.body) {
    headers.set('Content-Type', 'application/json');
  }
  if (tokens?.access_token) {
    headers.set('Authorization', `Bearer ${tokens.access_token}`);
  }

  const res = await fetch(`${API_BASE}${path}`, { ...init, headers });

  if (res.status === 401 && retry && tokens?.refresh_token) {
    const refreshed = await refreshAccessToken();
    if (refreshed) {
      return request<T>(path, init, false);
    }
  }

  if (!res.ok) {
    throw new ApiError(res.status, await parseError(res));
  }

  if (res.status === 204) {
    return undefined as T;
  }

  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

export const api = {
  login: async (email: string, password: string): Promise<AuthTokenResponse> => {
    const tokens = await request<AuthTokenResponse>('/auth/login', {
      method: 'POST',
      body: JSON.stringify({ email, password }),
    });
    setStoredTokens(tokens);
    return tokens;
  },

  register: async (payload: {
    name: string;
    email: string;
    password: string;
    phone_number: string;
  }): Promise<AuthTokenResponse> => {
    const tokens = await request<AuthTokenResponse>('/auth/register', {
      method: 'POST',
      body: JSON.stringify(payload),
    });
    setStoredTokens(tokens);
    return tokens;
  },

  logout: async (): Promise<void> => {
    try {
      await request<void>('/auth/logout', { method: 'POST' }, false);
    } finally {
      setStoredTokens(null);
    }
  },

  getMe: (): Promise<UserProfile> => request<UserProfile>('/users/me'),

  getSellerProducts: (skip = 0, take = 50): Promise<ProductSummary[]> =>
    request<ProductSummary[]>(`/seller/products?skip=${skip}&take=${take}`),

  getProductDetail: (id: string): Promise<ProductDetail> =>
    request<ProductDetail>(`/products/${id}`),

  createProduct: (payload: {
    name: string;
    description: string;
    brand: string;
    media_urls: string[];
  }): Promise<{ id: string }> =>
    request<{ id: string }>('/products', {
      method: 'POST',
      body: JSON.stringify(payload),
    }),

  createOptionType: (
    productId: string,
    payload: { name: string; display_order?: number }
  ): Promise<{ id: string }> =>
    request<{ id: string }>(`/products/${productId}/option-types`, {
      method: 'POST',
      body: JSON.stringify(payload),
    }),

  createOptionValue: (
    optionTypeId: string,
    payload: { value: string; media_url?: string | null; display_order?: number }
  ): Promise<{ id: string }> =>
    request<{ id: string }>(`/products/option-types/${optionTypeId}/option-values`, {
      method: 'POST',
      body: JSON.stringify(payload),
    }),

  createVariant: (
    productId: string,
    payload: {
      sku: string;
      price: number;
      media_url?: string | null;
      options: string[];
    }
  ): Promise<{ id: string }> =>
    request<{ id: string }>(`/products/${productId}/variants`, {
      method: 'POST',
      body: JSON.stringify(payload),
    }),

  adjustStock: (payload: {
    variant_id: string;
    quantity_delta: number;
    reason?: string;
  }): Promise<InventoryResponse> =>
    request<InventoryResponse>('/inventory/adjust', {
      method: 'POST',
      body: JSON.stringify(payload),
    }),

  getWallet: (): Promise<WalletSummary> => request<WalletSummary>('/wallet'),

  getWalletTransactions: (page = 1, pageSize = 20): Promise<ListWalletTransactionsResponse> =>
    request<ListWalletTransactionsResponse>(
      `/wallet/transactions?page=${page}&page_size=${pageSize}`
    ),
};
