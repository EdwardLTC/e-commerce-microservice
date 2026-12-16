import React, { useEffect, useState } from 'react';
import { ArrowLeft, Package, Plus, Minus, Loader2, RefreshCw, Star } from 'lucide-react';
import { api, ApiError } from '../api/client';
import type { NavRoute } from '../components/Layout';
import type { ProductDetail } from '../types';
import { formatCurrency } from '../utils/format';

interface ProductDetailPageProps {
  productId: string;
  onNavigate: (route: NavRoute) => void;
}

export const ProductDetailPage: React.FC<ProductDetailPageProps> = ({
  productId,
  onNavigate,
}) => {
  const [detail, setDetail] = useState<ProductDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [adjustingId, setAdjustingId] = useState<string | null>(null);
  const [deltas, setDeltas] = useState<Record<string, number>>({});

  const loadDetail = async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await api.getProductDetail(productId);
      setDetail(data);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Không thể tải chi tiết sản phẩm');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadDetail();
  }, [productId]);

  const handleAdjustStock = async (variantId: string, delta: number) => {
    if (!delta) return;
    setAdjustingId(variantId);
    setError(null);
    try {
      const updated = await api.adjustStock({
        variant_id: variantId,
        quantity_delta: delta,
        reason: delta > 0 ? 'Seller restock' : 'Seller stock correction',
      });
      setDetail((prev) =>
        prev
          ? {
              ...prev,
              variants: prev.variants.map((v) =>
                v.id === variantId
                  ? {
                      ...v,
                      stock: updated.available_quantity,
                      status: updated.available_quantity > 0 ? 'ACTIVE' : 'OUT_OF_STOCK',
                    }
                  : v
              ),
            }
          : prev
      );
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Không thể cập nhật tồn kho');
    } finally {
      setAdjustingId(null);
    }
  };

  const resolveOptionLabel = (variantId: string): string => {
    if (!detail) return '';
    const variant = detail.variants.find((v) => v.id === variantId);
    if (!variant || variant.selectedOptions.length === 0) return 'Mặc định';

    return variant.selectedOptions
      .map((so) => {
        const ot = detail.optionTypes.find((t) => t.id === so.optionTypeId);
        const ov = ot?.optionValues.find((v) => v.id === so.optionValueId);
        return ov ? `${ot?.name}: ${ov.value}` : '';
      })
      .filter(Boolean)
      .join(' · ');
  };

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <button
          type="button"
          onClick={() => onNavigate({ name: 'products' })}
          className="inline-flex items-center gap-2 text-sm font-medium text-slate-600 hover:text-slate-900"
        >
          <ArrowLeft className="h-4 w-4" />
          Quay lại danh sách
        </button>

        <button
          type="button"
          onClick={loadDetail}
          className="inline-flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-xs font-medium text-slate-700 hover:bg-slate-50"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
          Làm mới tồn kho
        </button>
      </div>

      {error && (
        <div className="rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
          {error}
        </div>
      )}

      {loading || !detail ? (
        <div className="rounded-2xl border border-slate-200 bg-white p-12 text-center text-sm text-slate-500">
          Đang tải chi tiết sản phẩm...
        </div>
      ) : (
        <>
          <div className="grid gap-6 rounded-2xl border border-slate-200/80 bg-white p-6 shadow-2xs md:grid-cols-3">
            <div className="aspect-square overflow-hidden rounded-xl border border-slate-200 bg-slate-100">
              {detail.mediaUrls[0] ? (
                <img
                  src={detail.mediaUrls[0]}
                  alt={detail.name}
                  className="h-full w-full object-cover"
                />
              ) : (
                <div className="flex h-full w-full items-center justify-center text-slate-300">
                  <Package className="h-12 w-12" />
                </div>
              )}
            </div>

            <div className="space-y-4 md:col-span-2">
              <div>
                <div className="text-xs font-semibold tracking-wide text-indigo-600 uppercase">
                  {detail.brand || 'No Brand'}
                </div>
                <h1 className="mt-1 text-2xl font-bold text-slate-900">{detail.name}</h1>
                <div className="mt-2 flex items-center gap-4 text-xs text-slate-500">
                  <span>Đã bán: {detail.totalSaleCount}</span>
                  <span className="inline-flex items-center gap-1 text-amber-500">
                    <Star className="h-3.5 w-3.5 fill-current" />
                    {detail.averageRating.toFixed(1)}
                  </span>
                  <span>ID: {detail.id}</span>
                </div>
              </div>

              <p className="text-sm leading-relaxed text-slate-600">
                {detail.description || 'Chưa có mô tả sản phẩm.'}
              </p>

              {detail.optionTypes.length > 0 && (
                <div className="space-y-2 border-t border-slate-100 pt-4">
                  <div className="text-xs font-semibold text-slate-500 uppercase">
                    Nhóm phân loại
                  </div>
                  <div className="flex flex-wrap gap-3">
                    {detail.optionTypes.map((ot) => (
                      <div
                        key={ot.id}
                        className="rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs"
                      >
                        <span className="font-semibold text-slate-800">{ot.name}: </span>
                        <span className="text-slate-600">
                          {ot.optionValues.map((v) => v.value).join(', ')}
                        </span>
                      </div>
                    ))}
                  </div>
                </div>
              )}
            </div>
          </div>

          {/* Variants & Stock Management */}
          <div className="overflow-hidden rounded-2xl border border-slate-200/80 bg-white shadow-2xs">
            <div className="border-b border-slate-100 px-6 py-4">
              <h2 className="text-base font-semibold text-slate-900">
                Danh sách biến thể & Điều chỉnh tồn kho ({detail.variants.length})
              </h2>
            </div>

            {detail.variants.length === 0 ? (
              <div className="p-8 text-center">
                <p className="text-sm text-slate-500">
                  Sản phẩm này đang ở trạng thái <strong>Bản nháp</strong> (chưa có biến thể nào).
                </p>
                <button
                  type="button"
                  onClick={() =>
                    onNavigate({ name: 'create-product', draftProductId: detail.id })
                  }
                  className="mt-4 inline-flex items-center gap-2 rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-700"
                >
                  <Plus className="h-4 w-4" />
                  Tiếp tục thiết lập phân loại & biến thể
                </button>
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead className="bg-slate-50 text-xs font-semibold text-slate-500 uppercase">
                    <tr>
                      <th className="px-6 py-3">SKU</th>
                      <th className="px-6 py-3">Phân loại</th>
                      <th className="px-6 py-3">Giá bán</th>
                      <th className="px-6 py-3">Tồn kho hiện tại</th>
                      <th className="px-6 py-3">Trạng thái</th>
                      <th className="px-6 py-3">Nhập / Xuất kho</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {detail.variants.map((v) => {
                      const deltaVal = deltas[v.id] ?? 10;
                      const busy = adjustingId === v.id;
                      return (
                        <tr key={v.id} className="hover:bg-slate-50/70">
                          <td className="px-6 py-3.5 font-mono text-xs font-semibold text-slate-800">
                            {v.sku}
                          </td>
                          <td className="px-6 py-3.5 text-xs text-slate-600">
                            {resolveOptionLabel(v.id)}
                          </td>
                          <td className="px-6 py-3.5 font-semibold text-slate-900">
                            {formatCurrency(v.price)}
                          </td>
                          <td className="px-6 py-3.5">
                            <span className="text-base font-bold text-slate-900">{v.stock}</span>
                          </td>
                          <td className="px-6 py-3.5">
                            <span
                              className={`rounded-full px-2.5 py-1 text-xs font-medium ${
                                v.stock > 0
                                  ? 'bg-emerald-50 text-emerald-700'
                                  : 'bg-rose-50 text-rose-700'
                              }`}
                            >
                              {v.status}
                            </span>
                          </td>
                          <td className="px-6 py-3.5">
                            <div className="flex items-center gap-1.5">
                              <input
                                type="number"
                                min={1}
                                value={deltaVal}
                                onChange={(e) =>
                                  setDeltas({ ...deltas, [v.id]: Math.max(1, Number(e.target.value)) })
                                }
                                className="w-16 rounded-lg border border-slate-200 px-2 py-1 text-xs outline-none"
                              />
                              <button
                                type="button"
                                disabled={busy}
                                onClick={() => handleAdjustStock(v.id, deltaVal)}
                                title="Nhập thêm kho"
                                className="inline-flex items-center gap-1 rounded-lg bg-emerald-600 px-2.5 py-1.5 text-xs font-semibold text-white hover:bg-emerald-700 disabled:opacity-50"
                              >
                                {busy ? (
                                  <Loader2 className="h-3.5 w-3.5 animate-spin" />
                                ) : (
                                  <Plus className="h-3.5 w-3.5" />
                                )}
                                Nhập
                              </button>
                              <button
                                type="button"
                                disabled={busy || v.stock <= 0}
                                onClick={() => handleAdjustStock(v.id, -Math.min(deltaVal, v.stock))}
                                title="Giảm kho"
                                className="inline-flex items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50 disabled:opacity-40"
                              >
                                <Minus className="h-3.5 w-3.5" />
                                Giảm
                              </button>
                            </div>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      )}
    </div>
  );
};
