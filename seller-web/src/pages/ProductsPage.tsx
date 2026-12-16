import React, { useEffect, useMemo, useState } from 'react';
import { Package, Search, PlusCircle, Star, ArrowRight, RefreshCw } from 'lucide-react';
import { api, ApiError } from '../api/client';
import type { NavRoute } from '../components/Layout';
import type { ProductSummary } from '../types';
import { formatCurrency } from '../utils/format';

interface ProductsPageProps {
  onNavigate: (route: NavRoute) => void;
}

export const ProductsPage: React.FC<ProductsPageProps> = ({ onNavigate }) => {
  const [products, setProducts] = useState<ProductSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<'all' | 'active' | 'draft'>('all');

  const loadProducts = async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await api.getSellerProducts(0, 100);
      setProducts(data);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Không thể tải danh sách sản phẩm');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadProducts();
  }, []);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return products.filter((p) => {
      if (statusFilter === 'active' && !p.isActive) return false;
      if (statusFilter === 'draft' && p.isActive) return false;
      if (!q) return true;
      return (
        p.name.toLowerCase().includes(q) ||
        p.brand.toLowerCase().includes(q) ||
        p.description.toLowerCase().includes(q)
      );
    });
  }, [products, search, statusFilter]);

  return (
    <div className="space-y-6">
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Sản phẩm của tôi</h1>
          <p className="mt-1 text-sm text-slate-500">
            Quản lý toàn bộ sản phẩm, phân loại biến thể và tồn kho của gian hàng.
          </p>
        </div>

        <div className="flex items-center gap-2.5">
          <button
            type="button"
            onClick={loadProducts}
            className="inline-flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-3.5 py-2.5 text-sm font-medium text-slate-700 transition hover:bg-slate-50"
          >
            <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} />
            Làm mới
          </button>
          <button
            type="button"
            onClick={() => onNavigate({ name: 'create-product' })}
            className="inline-flex items-center gap-2 rounded-xl bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white shadow-sm shadow-indigo-600/20 transition hover:bg-indigo-700"
          >
            <PlusCircle className="h-4 w-4" />
            Đăng sản phẩm
          </button>
        </div>
      </div>

      {/* Filters */}
      <div className="flex flex-col gap-3 rounded-2xl border border-slate-200/80 bg-white p-4 shadow-2xs sm:flex-row sm:items-center sm:justify-between">
        <div className="relative flex-1 sm:max-w-sm">
          <Search className="pointer-events-none absolute top-1/2 left-3.5 h-4 w-4 -translate-y-1/2 text-slate-400" />
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Tìm theo tên sản phẩm, thương hiệu..."
            className="w-full rounded-xl border border-slate-200 py-2 pr-3.5 pl-10 text-sm text-slate-900 outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-500/20"
          />
        </div>

        <div className="flex items-center gap-1.5 rounded-xl bg-slate-100 p-1">
          {[
            { key: 'all', label: `Tất cả (${products.length})` },
            { key: 'active', label: `Đang bán (${products.filter((p) => p.isActive).length})` },
            { key: 'draft', label: `Nháp (${products.filter((p) => !p.isActive).length})` },
          ].map((tab) => (
            <button
              key={tab.key}
              type="button"
              onClick={() => setStatusFilter(tab.key as 'all' | 'active' | 'draft')}
              className={`rounded-lg px-3 py-1.5 text-xs font-medium transition ${
                statusFilter === tab.key
                  ? 'bg-white text-slate-900 shadow-xs'
                  : 'text-slate-600 hover:text-slate-900'
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>
      </div>

      {error && (
        <div className="rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
          {error}
        </div>
      )}

      {/* Grid */}
      {loading ? (
        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {[1, 2, 3].map((i) => (
            <div
              key={i}
              className="h-72 animate-pulse rounded-2xl border border-slate-200 bg-white p-4"
            >
              <div className="h-40 rounded-xl bg-slate-100" />
              <div className="mt-4 h-4 w-2/3 rounded bg-slate-100" />
              <div className="mt-2 h-3 w-1/2 rounded bg-slate-100" />
            </div>
          ))}
        </div>
      ) : filtered.length === 0 ? (
        <div className="rounded-2xl border border-dashed border-slate-300 bg-white p-12 text-center">
          <Package className="mx-auto h-12 w-12 text-slate-300" />
          <h3 className="mt-3 text-base font-semibold text-slate-900">
            Không tìm thấy sản phẩm phù hợp
          </h3>
          <p className="mt-1 text-sm text-slate-500">
            Thử đổi bộ lọc tìm kiếm hoặc tạo sản phẩm mới cho gian hàng của bạn.
          </p>
          <button
            type="button"
            onClick={() => onNavigate({ name: 'create-product' })}
            className="mt-5 inline-flex items-center gap-2 rounded-xl bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700"
          >
            <PlusCircle className="h-4 w-4" />
            Đăng sản phẩm mới
          </button>
        </div>
      ) : (
        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {filtered.map((product) => (
            <div
              key={product.id}
              onClick={() => onNavigate({ name: 'product-detail', productId: product.id })}
              className="group flex cursor-pointer flex-col overflow-hidden rounded-2xl border border-slate-200/80 bg-white shadow-2xs transition hover:-translate-y-0.5 hover:border-indigo-300 hover:shadow-md"
            >
              <div className="relative aspect-[16/10] w-full overflow-hidden bg-slate-100">
                {product.mediaUrls[0] ? (
                  <img
                    src={product.mediaUrls[0]}
                    alt={product.name}
                    className="h-full w-full object-cover transition duration-300 group-hover:scale-105"
                  />
                ) : (
                  <div className="flex h-full w-full items-center justify-center text-slate-300">
                    <Package className="h-10 w-10" />
                  </div>
                )}
                <span
                  className={`absolute top-3 right-3 rounded-full px-2.5 py-1 text-xs font-semibold shadow-xs backdrop-blur-md ${
                    product.isActive
                      ? 'bg-emerald-500/90 text-white'
                      : 'bg-amber-500/90 text-white'
                  }`}
                >
                  {product.isActive ? 'Đang bán' : 'Nháp'}
                </span>
              </div>

              <div className="flex flex-1 flex-col justify-between p-5">
                <div>
                  <div className="text-xs font-medium tracking-wide text-indigo-600 uppercase">
                    {product.brand || 'No Brand'}
                  </div>
                  <h3 className="mt-1 line-clamp-1 text-base font-semibold text-slate-900 group-hover:text-indigo-600">
                    {product.name}
                  </h3>
                  <p className="mt-1 line-clamp-2 text-xs leading-relaxed text-slate-500">
                    {product.description || 'Chưa có mô tả sản phẩm.'}
                  </p>
                </div>

                <div className="mt-4 flex items-center justify-between border-t border-slate-100 pt-3.5">
                  <div>
                    <div className="text-sm font-bold text-slate-900">
                      {product.minPrice > 0
                        ? product.minPrice === product.maxPrice
                          ? formatCurrency(product.minPrice)
                          : `${formatCurrency(product.minPrice)} – ${formatCurrency(product.maxPrice)}`
                        : 'Chưa có biến thể'}
                    </div>
                    <div className="mt-0.5 flex items-center gap-2 text-xs text-slate-500">
                      <span>Đã bán {product.totalSaleCount}</span>
                      <span>·</span>
                      <span className="inline-flex items-center gap-0.5 text-amber-500">
                        <Star className="h-3 w-3 fill-current" />
                        {product.rating.toFixed(1)}
                      </span>
                    </div>
                  </div>
                  <span className="inline-flex items-center gap-1 text-xs font-semibold text-indigo-600">
                    Quản lý <ArrowRight className="h-3.5 w-3.5" />
                  </span>
                </div>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};
