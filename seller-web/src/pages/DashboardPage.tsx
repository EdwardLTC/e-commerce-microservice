import React, { useEffect, useState } from 'react';
import {
  Package,
  CheckCircle2,
  FileEdit,
  Wallet,
  PlusCircle,
  ArrowUpRight,
  TrendingUp,
} from 'lucide-react';
import { api } from '../api/client';
import type { NavRoute } from '../components/Layout';
import type { ProductSummary, WalletSummary } from '../types';
import { formatCurrency } from '../utils/format';

interface DashboardPageProps {
  onNavigate: (route: NavRoute) => void;
}

export const DashboardPage: React.FC<DashboardPageProps> = ({ onNavigate }) => {
  const [products, setProducts] = useState<ProductSummary[]>([]);
  const [wallet, setWallet] = useState<WalletSummary | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const [prodRes, walletRes] = await Promise.allSettled([
          api.getSellerProducts(0, 50),
          api.getWallet(),
        ]);
        if (!active) return;
        if (prodRes.status === 'fulfilled') setProducts(prodRes.value);
        if (walletRes.status === 'fulfilled') setWallet(walletRes.value);
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, []);

  const activeCount = products.filter((p) => p.isActive).length;
  const draftCount = products.filter((p) => !p.isActive).length;
  const totalSales = products.reduce((sum, p) => sum + p.totalSaleCount, 0);

  return (
    <div className="space-y-6">
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Tổng quan gian hàng</h1>
          <p className="mt-1 text-sm text-slate-500">
            Theo dõi nhanh danh mục sản phẩm, trạng thái đăng bán và số dư ví.
          </p>
        </div>
        <button
          type="button"
          onClick={() => onNavigate({ name: 'create-product' })}
          className="inline-flex items-center gap-2 self-start rounded-xl bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white shadow-sm shadow-indigo-600/20 transition hover:bg-indigo-700"
        >
          <PlusCircle className="h-4 w-4" />
          Đăng sản phẩm mới
        </button>
      </div>

      {/* KPI Cards */}
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <div className="rounded-2xl border border-slate-200/80 bg-white p-5 shadow-2xs">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold tracking-wide text-slate-500 uppercase">
              Tổng sản phẩm
            </span>
            <span className="rounded-lg bg-indigo-50 p-2 text-indigo-600">
              <Package className="h-4 w-4" />
            </span>
          </div>
          <div className="mt-3 text-3xl font-bold text-slate-900">
            {loading ? '—' : products.length}
          </div>
          <div className="mt-1 text-xs text-slate-500">Đã bán {totalSales} đơn</div>
        </div>

        <div className="rounded-2xl border border-slate-200/80 bg-white p-5 shadow-2xs">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold tracking-wide text-slate-500 uppercase">
              Đang mở bán
            </span>
            <span className="rounded-lg bg-emerald-50 p-2 text-emerald-600">
              <CheckCircle2 className="h-4 w-4" />
            </span>
          </div>
          <div className="mt-3 text-3xl font-bold text-slate-900">
            {loading ? '—' : activeCount}
          </div>
          <div className="mt-1 text-xs text-emerald-600">Hiển thị trên sàn</div>
        </div>

        <div className="rounded-2xl border border-slate-200/80 bg-white p-5 shadow-2xs">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold tracking-wide text-slate-500 uppercase">
              Bản nháp (Chưa có SKU)
            </span>
            <span className="rounded-lg bg-amber-50 p-2 text-amber-600">
              <FileEdit className="h-4 w-4" />
            </span>
          </div>
          <div className="mt-3 text-3xl font-bold text-slate-900">
            {loading ? '—' : draftCount}
          </div>
          <div className="mt-1 text-xs text-slate-500">Thêm biến thể để kích hoạt</div>
        </div>

        <div
          onClick={() => onNavigate({ name: 'wallet' })}
          className="cursor-pointer rounded-2xl border border-slate-200/80 bg-white p-5 shadow-2xs transition hover:border-indigo-300"
        >
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold tracking-wide text-slate-500 uppercase">
              Số dư khả dụng
            </span>
            <span className="rounded-lg bg-violet-50 p-2 text-violet-600">
              <Wallet className="h-4 w-4" />
            </span>
          </div>
          <div className="mt-3 text-2xl font-bold text-slate-900">
            {loading
              ? '—'
              : wallet
                ? formatCurrency(wallet.availableBalance, wallet.currency)
                : '0 ₫'}
          </div>
          <div className="mt-1 flex items-center gap-1 text-xs text-indigo-600">
            Xem chi tiết ví <ArrowUpRight className="h-3.5 w-3.5" />
          </div>
        </div>
      </div>

      {/* Recent Products */}
      <div className="rounded-2xl border border-slate-200/80 bg-white shadow-2xs">
        <div className="flex items-center justify-between border-b border-slate-100 px-6 py-4">
          <div className="flex items-center gap-2">
            <TrendingUp className="h-4.5 w-4.5 text-indigo-600" />
            <h2 className="text-base font-semibold text-slate-900">Sản phẩm gần đây</h2>
          </div>
          <button
            type="button"
            onClick={() => onNavigate({ name: 'products' })}
            className="text-sm font-medium text-indigo-600 hover:text-indigo-700"
          >
            Xem tất cả
          </button>
        </div>

        {loading ? (
          <div className="p-8 text-center text-sm text-slate-500">Đang tải dữ liệu...</div>
        ) : products.length === 0 ? (
          <div className="p-10 text-center">
            <Package className="mx-auto h-10 w-10 text-slate-300" />
            <h3 className="mt-3 text-sm font-semibold text-slate-900">Chưa có sản phẩm nào</h3>
            <p className="mt-1 text-xs text-slate-500">
              Hãy bắt đầu tạo sản phẩm đầu tiên để đưa lên sàn thương mại điện tử.
            </p>
            <button
              type="button"
              onClick={() => onNavigate({ name: 'create-product' })}
              className="mt-4 inline-flex items-center gap-2 rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-700"
            >
              <PlusCircle className="h-4 w-4" />
              Tạo sản phẩm đầu tiên
            </button>
          </div>
        ) : (
          <div className="divide-y divide-slate-100">
            {products.slice(0, 5).map((product) => (
              <div
                key={product.id}
                onClick={() => onNavigate({ name: 'product-detail', productId: product.id })}
                className="flex cursor-pointer items-center justify-between gap-4 px-6 py-3.5 transition hover:bg-slate-50"
              >
                <div className="flex min-w-0 items-center gap-4">
                  <div className="h-12 w-12 shrink-0 overflow-hidden rounded-xl border border-slate-200 bg-slate-100">
                    {product.mediaUrls[0] ? (
                      <img
                        src={product.mediaUrls[0]}
                        alt={product.name}
                        className="h-full w-full object-cover"
                      />
                    ) : (
                      <div className="flex h-full w-full items-center justify-center text-slate-400">
                        <Package className="h-5 w-5" />
                      </div>
                    )}
                  </div>
                  <div className="min-w-0">
                    <div className="truncate text-sm font-semibold text-slate-900">
                      {product.name}
                    </div>
                    <div className="mt-0.5 text-xs text-slate-500">
                      {product.brand || 'Không thương hiệu'} · Đã bán {product.totalSaleCount}
                    </div>
                  </div>
                </div>

                <div className="flex items-center gap-4">
                  <div className="text-right">
                    <div className="text-sm font-semibold text-slate-900">
                      {product.minPrice > 0
                        ? product.minPrice === product.maxPrice
                          ? formatCurrency(product.minPrice)
                          : `${formatCurrency(product.minPrice)} – ${formatCurrency(product.maxPrice)}`
                        : 'Chưa có giá'}
                    </div>
                  </div>
                  <span
                    className={`rounded-full px-2.5 py-1 text-xs font-medium ${
                      product.isActive
                        ? 'bg-emerald-50 text-emerald-700'
                        : 'bg-amber-50 text-amber-700'
                    }`}
                  >
                    {product.isActive ? 'Đang bán' : 'Nháp'}
                  </span>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
};
