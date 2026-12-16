export interface AuthTokenResponse {
  access_token: string;
  refresh_token: string;
  expires_in: number;
  token_type: string;
}

export interface UserProfile {
  id: string;
  name: string;
  email: string;
}

export interface ProductSummary {
  id: string;
  sellerId: string;
  name: string;
  description: string;
  brand: string;
  minPrice: number;
  maxPrice: number;
  totalSaleCount: number;
  rating: number;
  mediaUrls: string[];
  isActive: boolean;
}

export interface OptionValue {
  id: string;
  value: string;
  mediaUrl: string;
  displayOrder: number;
}

export interface OptionType {
  id: string;
  name: string;
  displayOrder: number;
  optionValues: OptionValue[];
}

export interface SelectedOption {
  optionTypeId: string;
  optionValueId: string;
}

export interface ProductVariant {
  id: string;
  sku: string;
  price: number;
  salePrice: number;
  stock: number;
  status: string;
  mediaUrl: string;
  selectedOptions: SelectedOption[];
}

export interface ProductDetail {
  id: string;
  name: string;
  description: string;
  brand: string;
  totalSaleCount: number;
  averageRating: number;
  mediaUrls: string[];
  optionTypes: OptionType[];
  variants: ProductVariant[];
}

export interface InventoryResponse {
  variant_id: string;
  available_quantity: number;
  reserved_quantity: number;
}

export interface WalletSummary {
  id: string;
  userId: string;
  currency: string;
  availableBalance: number;
  pendingBalance: number;
  status: string;
  createdAt?: string | null;
  updatedAt?: string | null;
}

export interface WalletTransaction {
  id: string;
  walletId: string;
  userId: string;
  type: string;
  direction: string;
  amount: number;
  balanceAfter: number;
  referenceType: string;
  referenceId: string;
  description: string;
  createdAt?: string | null;
}

export interface ListWalletTransactionsResponse {
  transactions: WalletTransaction[];
  totalCount: number;
}
