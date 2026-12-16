import React, { useMemo, useState } from 'react';
import {
  Check,
  ChevronLeft,
  ChevronRight,
  ImagePlus,
  Layers,
  Loader2,
  PackageCheck,
  Plus,
  Sparkles,
  Trash2,
} from 'lucide-react';
import { api, ApiError } from '../api/client';
import type { NavRoute } from '../components/Layout';
import { formatCurrency, slugifySku } from '../utils/format';

interface DraftOptionValue {
  localId: string;
  value: string;
  mediaUrl: string;
}

interface DraftOptionType {
  localId: string;
  name: string;
  values: DraftOptionValue[];
}

interface DraftVariantRow {
  key: string;
  label: string;
  optionValueLocalIds: string[];
  sku: string;
  price: number;
  initialStock: number;
  mediaUrl: string;
}

interface CreateProductWizardProps {
  onNavigate: (route: NavRoute) => void;
}

const STEPS = [
  { id: 1, title: 'Thông tin & Hình ảnh' },
  { id: 2, title: 'Phân loại hàng' },
  { id: 3, title: 'Biến thể & Tồn kho' },
  { id: 4, title: 'Xác nhận & Đăng' },
];

function uid(): string {
  return Math.random().toString(36).slice(2, 10);
}

export const CreateProductWizard: React.FC<CreateProductWizardProps> = ({ onNavigate }) => {
  const [step, setStep] = useState(1);

  // Step 1
  const [name, setName] = useState('');
  const [brand, setBrand] = useState('');
  const [description, setDescription] = useState('');
  const [mediaUrlInput, setMediaUrlInput] = useState('');
  const [mediaUrls, setMediaUrls] = useState<string[]>([]);

  // Step 2
  const [optionTypes, setOptionTypes] = useState<DraftOptionType[]>([
    {
      localId: uid(),
      name: 'Màu sắc',
      values: [
        { localId: uid(), value: 'Đen', mediaUrl: '' },
        { localId: uid(), value: 'Trắng', mediaUrl: '' },
      ],
    },
    {
      localId: uid(),
      name: 'Kích cỡ',
      values: [
        { localId: uid(), value: 'M', mediaUrl: '' },
        { localId: uid(), value: 'L', mediaUrl: '' },
      ],
    },
  ]);

  // Step 3
  const [variantOverrides, setVariantOverrides] = useState<
    Record<string, { sku?: string; price?: number; initialStock?: number; mediaUrl?: string }>
  >({});
  const [bulkPrice, setBulkPrice] = useState('250000');
  const [bulkStock, setBulkStock] = useState('50');

  // Step 4 / Publish state
  const [publishing, setPublishing] = useState(false);
  const [publishLog, setPublishLog] = useState<string[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [createdProductId, setCreatedProductId] = useState<string | null>(null);

  const validOptionTypes = useMemo(
    () =>
      optionTypes
        .map((ot) => ({
          ...ot,
          name: ot.name.trim(),
          values: ot.values.filter((v) => v.value.trim() !== ''),
        }))
        .filter((ot) => ot.name !== '' && ot.values.length > 0),
    [optionTypes]
  );

  const variantRows: DraftVariantRow[] = useMemo(() => {
    const baseSku = slugifySku(name || 'PROD') || 'PROD';
    if (validOptionTypes.length === 0) {
      const key = 'default';
      const ov = variantOverrides[key] ?? {};
      return [
        {
          key,
          label: 'Mặc định',
          optionValueLocalIds: [],
          sku: ov.sku ?? `${baseSku}-DEFAULT`,
          price: ov.price ?? 199000,
          initialStock: ov.initialStock ?? 20,
          mediaUrl: ov.mediaUrl ?? mediaUrls[0] ?? '',
        },
      ];
    }

    let combos: Array<{ labels: string[]; ids: string[]; mediaUrl: string }> = [
      { labels: [], ids: [], mediaUrl: '' },
    ];

    for (const ot of validOptionTypes) {
      const next: typeof combos = [];
      for (const combo of combos) {
        for (const val of ot.values) {
          next.push({
            labels: [...combo.labels, val.value.trim()],
            ids: [...combo.ids, val.localId],
            mediaUrl: combo.mediaUrl || val.mediaUrl.trim(),
          });
        }
      }
      combos = next;
    }

    return combos.map((c) => {
      const key = c.ids.join('_');
      const ov = variantOverrides[key] ?? {};
      const skuSuffix = c.labels.map((l) => slugifySku(l)).join('-');
      return {
        key,
        label: c.labels.join(' / '),
        optionValueLocalIds: c.ids,
        sku: ov.sku ?? `${baseSku}-${skuSuffix}`,
        price: ov.price ?? 250000,
        initialStock: ov.initialStock ?? 50,
        mediaUrl: ov.mediaUrl ?? (c.mediaUrl || mediaUrls[0] || ''),
      };
    });
  }, [name, validOptionTypes, variantOverrides, mediaUrls]);

  const addMediaUrl = () => {
    const trimmed = mediaUrlInput.trim();
    if (!trimmed) return;
    if (!mediaUrls.includes(trimmed)) {
      setMediaUrls([...mediaUrls, trimmed]);
    }
    setMediaUrlInput('');
  };

  const applyBulk = () => {
    const p = Number(bulkPrice);
    const s = Number(bulkStock);
    const next: typeof variantOverrides = { ...variantOverrides };
    for (const row of variantRows) {
      next[row.key] = {
        ...next[row.key],
        price: Number.isFinite(p) && p > 0 ? p : row.price,
        initialStock: Number.isFinite(s) && s >= 0 ? Math.floor(s) : row.initialStock,
      };
    }
    setVariantOverrides(next);
  };

  const handlePublish = async () => {
    setError(null);
    setPublishing(true);
    setPublishLog([]);

    const log = (msg: string) => setPublishLog((prev) => [...prev, msg]);

    try {
      log('1/4 Đang tạo sản phẩm gốc...');
      const createdProduct = await api.createProduct({
        name: name.trim(),
        brand: brand.trim() || 'Generic',
        description: description.trim() || name.trim(),
        media_urls: mediaUrls,
      });
      const productId = createdProduct.id;

      // Map local optionValueId -> backend UUID
      const optionValueIdMap = new Map<string, string>();

      if (validOptionTypes.length > 0) {
        log(`2/4 Đang tạo ${validOptionTypes.length} nhóm phân loại...`);
        for (let i = 0; i < validOptionTypes.length; i++) {
          const ot = validOptionTypes[i];
          const createdOt = await api.createOptionType(productId, {
            name: ot.name,
            display_order: i + 1,
          });
          for (let j = 0; j < ot.values.length; j++) {
            const ov = ot.values[j];
            const createdOv = await api.createOptionValue(createdOt.id, {
              value: ov.value.trim(),
              media_url: ov.mediaUrl.trim() || null,
              display_order: j + 1,
            });
            optionValueIdMap.set(ov.localId, createdOv.id);
          }
        }
      } else {
        log('2/4 Bỏ qua phân loại (sản phẩm đơn biến thể)...');
      }

      log(`3/4 Đang tạo ${variantRows.length} biến thể SKU & kích hoạt sản phẩm...`);
      const createdVariants: Array<{ id: string; sku: string; initialStock: number }> = [];
      for (const row of variantRows) {
        const mappedOptions = row.optionValueLocalIds
          .map((lid) => optionValueIdMap.get(lid))
          .filter((id): id is string => Boolean(id));

        const createdVar = await api.createVariant(productId, {
          sku: row.sku.trim(),
          price: Number(row.price),
          media_url: row.mediaUrl.trim() || null,
          options: mappedOptions,
        });
        createdVariants.push({
          id: createdVar.id,
          sku: row.sku,
          initialStock: row.initialStock,
        });
      }

      log('4/4 Đang cập nhật tồn kho ban đầu vào Inventory Service...');
      for (const v of createdVariants) {
        if (v.initialStock > 0) {
          await api.adjustStock({
            variant_id: v.id,
            quantity_delta: v.initialStock,
            reason: `Initial stock for ${v.sku}`,
          });
        }
      }

      log('Hoàn tất! Sản phẩm đã được đăng bán trên sàn.');
      setCreatedProductId(productId);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Có lỗi xảy ra khi đăng sản phẩm');
    } finally {
      setPublishing(false);
    }
  };

  if (createdProductId) {
    return (
      <div className="mx-auto max-w-xl rounded-2xl border border-emerald-200 bg-white p-10 text-center shadow-sm">
        <div className="mx-auto flex h-16 w-16 items-center justify-center rounded-2xl bg-emerald-50 text-emerald-600">
          <PackageCheck className="h-8 w-8" />
        </div>
        <h2 className="mt-5 text-2xl font-bold text-slate-900">Đăng sản phẩm thành công!</h2>
        <p className="mt-2 text-sm text-slate-600">
          Sản phẩm <span className="font-semibold text-slate-900">{name}</span> cùng{' '}
          {variantRows.length} biến thể và tồn kho đã sẵn sàng mở bán.
        </p>

        <div className="mt-7 flex flex-col justify-center gap-3 sm:flex-row">
          <button
            type="button"
            onClick={() => onNavigate({ name: 'product-detail', productId: createdProductId })}
            className="rounded-xl bg-indigo-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700"
          >
            Xem chi tiết & Tồn kho
          </button>
          <button
            type="button"
            onClick={() => onNavigate({ name: 'products' })}
            className="rounded-xl border border-slate-200 px-5 py-2.5 text-sm font-semibold text-slate-700 hover:bg-slate-50"
          >
            Về danh sách sản phẩm
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-5xl space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Đăng sản phẩm mới</h1>
          <p className="mt-1 text-sm text-slate-500">
            Hoàn thành 4 bước để thiết lập thông tin, phân loại, SKU và tồn kho ban đầu.
          </p>
        </div>
        <button
          type="button"
          onClick={() => onNavigate({ name: 'products' })}
          className="text-sm font-medium text-slate-500 hover:text-slate-800"
        >
          Hủy bỏ
        </button>
      </div>

      {/* Stepper */}
      <div className="grid grid-cols-2 gap-3 rounded-2xl border border-slate-200/80 bg-white p-4 shadow-2xs sm:grid-cols-4">
        {STEPS.map((s) => {
          const done = step > s.id;
          const active = step === s.id;
          return (
            <button
              key={s.id}
              type="button"
              onClick={() => {
                if (!publishing && (s.id < step || (s.id === 2 && name.trim()))) {
                  setStep(s.id);
                }
              }}
              className={`flex items-center gap-3 rounded-xl px-3 py-2.5 text-left transition ${
                active
                  ? 'bg-indigo-50 text-indigo-700 ring-1 ring-indigo-200'
                  : done
                    ? 'text-emerald-700 hover:bg-slate-50'
                    : 'text-slate-400'
              }`}
            >
              <span
                className={`flex h-7 w-7 shrink-0 items-center justify-center rounded-full text-xs font-bold ${
                  active
                    ? 'bg-indigo-600 text-white'
                    : done
                      ? 'bg-emerald-500 text-white'
                      : 'bg-slate-100 text-slate-500'
                }`}
              >
                {done ? <Check className="h-4 w-4" /> : s.id}
              </span>
              <span className="text-xs font-semibold sm:text-sm">{s.title}</span>
            </button>
          );
        })}
      </div>

      {error && (
        <div className="rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
          {error}
        </div>
      )}

      {/* Step 1: Basic Info */}
      {step === 1 && (
        <div className="grid gap-6 lg:grid-cols-3">
          <div className="space-y-5 rounded-2xl border border-slate-200/80 bg-white p-6 shadow-2xs lg:col-span-2">
            <div>
              <label className="mb-1.5 block text-xs font-semibold text-slate-600 uppercase">
                Tên sản phẩm *
              </label>
              <input
                type="text"
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="VD: Áo Thun Cotton Oversize Essential"
                className="w-full rounded-xl border border-slate-200 px-3.5 py-2.5 text-sm outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-500/20"
              />
            </div>

            <div>
              <label className="mb-1.5 block text-xs font-semibold text-slate-600 uppercase">
                Thương hiệu
              </label>
              <input
                type="text"
                value={brand}
                onChange={(e) => setBrand(e.target.value)}
                placeholder="VD: LocalBrand Studio"
                className="w-full rounded-xl border border-slate-200 px-3.5 py-2.5 text-sm outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-500/20"
              />
            </div>

            <div>
              <label className="mb-1.5 block text-xs font-semibold text-slate-600 uppercase">
                Mô tả chi tiết
              </label>
              <textarea
                rows={4}
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                placeholder="Chất liệu, form dáng, hướng dẫn bảo quản..."
                className="w-full rounded-xl border border-slate-200 px-3.5 py-2.5 text-sm outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-500/20"
              />
            </div>
          </div>

          <div className="space-y-4 rounded-2xl border border-slate-200/80 bg-white p-6 shadow-2xs">
            <div className="flex items-center justify-between">
              <label className="text-xs font-semibold text-slate-600 uppercase">
                Hình ảnh sản phẩm (URL)
              </label>
              <button
                type="button"
                onClick={() => {
                  const sample =
                    'https://images.unsplash.com/photo-1521572163474-6864f9cf17ab?w=800';
                  if (!mediaUrls.includes(sample)) setMediaUrls([...mediaUrls, sample]);
                }}
                className="text-xs font-medium text-indigo-600 hover:text-indigo-700"
              >
                + Ảnh mẫu
              </button>
            </div>

            <div className="flex gap-2">
              <input
                type="url"
                value={mediaUrlInput}
                onChange={(e) => setMediaUrlInput(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter') {
                    e.preventDefault();
                    addMediaUrl();
                  }
                }}
                placeholder="https://..."
                className="min-w-0 flex-1 rounded-xl border border-slate-200 px-3 py-2 text-xs outline-none focus:border-indigo-500"
              />
              <button
                type="button"
                onClick={addMediaUrl}
                className="rounded-xl bg-slate-900 px-3 py-2 text-xs font-semibold text-white hover:bg-slate-800"
              >
                Thêm
              </button>
            </div>

            {mediaUrls.length === 0 ? (
              <div className="flex h-44 flex-col items-center justify-center rounded-xl border border-dashed border-slate-200 bg-slate-50 text-slate-400">
                <ImagePlus className="h-8 w-8" />
                <span className="mt-2 text-xs">Chưa có hình ảnh</span>
              </div>
            ) : (
              <div className="grid grid-cols-2 gap-2.5">
                {mediaUrls.map((url, idx) => (
                  <div
                    key={url}
                    className="group relative aspect-square overflow-hidden rounded-xl border border-slate-200 bg-slate-100"
                  >
                    <img src={url} alt="" className="h-full w-full object-cover" />
                    <button
                      type="button"
                      onClick={() => setMediaUrls(mediaUrls.filter((_, i) => i !== idx))}
                      className="absolute top-1.5 right-1.5 rounded-lg bg-slate-900/75 p-1 text-white opacity-0 transition group-hover:opacity-100"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {/* Step 2: Option Types & Values */}
      {step === 2 && (
        <div className="space-y-4 rounded-2xl border border-slate-200/80 bg-white p-6 shadow-2xs">
          <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
            <div>
              <h2 className="flex items-center gap-2 text-base font-semibold text-slate-900">
                <Layers className="h-4.5 w-4.5 text-indigo-600" />
                Nhóm phân loại hàng
              </h2>
              <p className="mt-0.5 text-xs text-slate-500">
                Ví dụ: Màu sắc, Kích cỡ. Nếu sản phẩm không có phân loại, bạn có thể xóa hết để tạo
                1 SKU mặc định.
              </p>
            </div>
            <button
              type="button"
              onClick={() =>
                setOptionTypes([
                  ...optionTypes,
                  { localId: uid(), name: '', values: [{ localId: uid(), value: '', mediaUrl: '' }] },
                ])
              }
              className="inline-flex items-center gap-1.5 rounded-xl border border-indigo-200 bg-indigo-50 px-3.5 py-2 text-xs font-semibold text-indigo-700 hover:bg-indigo-100"
            >
              <Plus className="h-4 w-4" />
              Thêm nhóm phân loại
            </button>
          </div>

          <div className="space-y-4">
            {optionTypes.map((ot, otIdx) => (
              <div
                key={ot.localId}
                className="rounded-xl border border-slate-200 bg-slate-50/60 p-4"
              >
                <div className="flex items-center gap-3">
                  <input
                    type="text"
                    value={ot.name}
                    onChange={(e) => {
                      const next = [...optionTypes];
                      next[otIdx].name = e.target.value;
                      setOptionTypes(next);
                    }}
                    placeholder="Tên nhóm (VD: Màu sắc)"
                    className="w-full max-w-xs rounded-xl border border-slate-200 bg-white px-3 py-2 text-sm font-medium outline-none focus:border-indigo-500"
                  />
                  <button
                    type="button"
                    onClick={() =>
                      setOptionTypes(optionTypes.filter((_, idx) => idx !== otIdx))
                    }
                    className="ml-auto rounded-lg p-2 text-slate-400 hover:bg-rose-50 hover:text-rose-600"
                  >
                    <Trash2 className="h-4 w-4" />
                  </button>
                </div>

                <div className="mt-3 flex flex-wrap items-center gap-2.5">
                  {ot.values.map((ov, ovIdx) => (
                    <div
                      key={ov.localId}
                      className="flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white p-1.5 pl-3"
                    >
                      <input
                        type="text"
                        value={ov.value}
                        onChange={(e) => {
                          const next = [...optionTypes];
                          next[otIdx].values[ovIdx].value = e.target.value;
                          setOptionTypes(next);
                        }}
                        placeholder="Giá trị (VD: Đen)"
                        className="w-28 text-xs font-medium text-slate-800 outline-none"
                      />
                      <button
                        type="button"
                        onClick={() => {
                          const next = [...optionTypes];
                          next[otIdx].values = next[otIdx].values.filter((_, i) => i !== ovIdx);
                          setOptionTypes(next);
                        }}
                        className="rounded-lg p-1 text-slate-400 hover:bg-rose-50 hover:text-rose-600"
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  ))}
                  <button
                    type="button"
                    onClick={() => {
                      const next = [...optionTypes];
                      next[otIdx].values.push({ localId: uid(), value: '', mediaUrl: '' });
                      setOptionTypes(next);
                    }}
                    className="inline-flex items-center gap-1 rounded-xl border border-dashed border-slate-300 px-3 py-2 text-xs font-medium text-slate-600 hover:border-indigo-400 hover:text-indigo-600"
                  >
                    <Plus className="h-3.5 w-3.5" /> Thêm giá trị
                  </button>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* Step 3: Variant Matrix & Initial Stock */}
      {step === 3 && (
        <div className="space-y-4 rounded-2xl border border-slate-200/80 bg-white p-6 shadow-2xs">
          <div className="flex flex-col justify-between gap-4 border-b border-slate-100 pb-4 lg:flex-row lg:items-center">
            <div>
              <h2 className="flex items-center gap-2 text-base font-semibold text-slate-900">
                <Sparkles className="h-4.5 w-4.5 text-indigo-600" />
                Ma trận biến thể ({variantRows.length} SKU)
              </h2>
              <p className="mt-0.5 text-xs text-slate-500">
                Chỉnh sửa mã SKU, giá bán và số lượng tồn kho ban đầu cho từng biến thể.
              </p>
            </div>

            <div className="flex flex-wrap items-center gap-2 rounded-xl bg-slate-50 p-2">
              <input
                type="number"
                min={0}
                value={bulkPrice}
                onChange={(e) => setBulkPrice(e.target.value)}
                placeholder="Giá đồng loạt"
                className="w-32 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs outline-none"
              />
              <input
                type="number"
                min={0}
                value={bulkStock}
                onChange={(e) => setBulkStock(e.target.value)}
                placeholder="Kho đồng loạt"
                className="w-28 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs outline-none"
              />
              <button
                type="button"
                onClick={applyBulk}
                className="rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white hover:bg-slate-800"
              >
                Áp dụng tất cả
              </button>
            </div>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="bg-slate-50 text-xs font-semibold text-slate-500 uppercase">
                <tr>
                  <th className="px-4 py-3">Phân loại</th>
                  <th className="px-4 py-3">SKU</th>
                  <th className="px-4 py-3">Giá bán (VNĐ)</th>
                  <th className="px-4 py-3">Tồn kho ban đầu</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {variantRows.map((row) => (
                  <tr key={row.key}>
                    <td className="px-4 py-3 font-medium text-slate-800">{row.label}</td>
                    <td className="px-4 py-3">
                      <input
                        type="text"
                        value={row.sku}
                        onChange={(e) =>
                          setVariantOverrides({
                            ...variantOverrides,
                            [row.key]: { ...variantOverrides[row.key], sku: e.target.value },
                          })
                        }
                        className="w-44 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs font-mono outline-none focus:border-indigo-500"
                      />
                    </td>
                    <td className="px-4 py-3">
                      <input
                        type="number"
                        min={1}
                        value={row.price}
                        onChange={(e) =>
                          setVariantOverrides({
                            ...variantOverrides,
                            [row.key]: {
                              ...variantOverrides[row.key],
                              price: Number(e.target.value),
                            },
                          })
                        }
                        className="w-32 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs outline-none focus:border-indigo-500"
                      />
                    </td>
                    <td className="px-4 py-3">
                      <input
                        type="number"
                        min={0}
                        value={row.initialStock}
                        onChange={(e) =>
                          setVariantOverrides({
                            ...variantOverrides,
                            [row.key]: {
                              ...variantOverrides[row.key],
                              initialStock: Number(e.target.value),
                            },
                          })
                        }
                        className="w-24 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs outline-none focus:border-indigo-500"
                      />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Step 4: Review & Publish */}
      {step === 4 && (
        <div className="space-y-5 rounded-2xl border border-slate-200/80 bg-white p-6 shadow-2xs">
          <h2 className="text-lg font-bold text-slate-900">Xác nhận thông tin trước khi đăng</h2>

          <div className="grid gap-4 rounded-xl bg-slate-50 p-4 sm:grid-cols-3">
            <div>
              <div className="text-xs text-slate-500">Tên sản phẩm</div>
              <div className="mt-0.5 font-semibold text-slate-900">{name}</div>
            </div>
            <div>
              <div className="text-xs text-slate-500">Thương hiệu</div>
              <div className="mt-0.5 font-semibold text-slate-900">{brand || 'Generic'}</div>
            </div>
            <div>
              <div className="text-xs text-slate-500">Số lượng biến thể</div>
              <div className="mt-0.5 font-semibold text-indigo-600">{variantRows.length} SKU</div>
            </div>
          </div>

          <div className="max-h-64 overflow-y-auto rounded-xl border border-slate-200">
            <table className="w-full text-left text-xs">
              <thead className="bg-slate-50 text-slate-500 uppercase">
                <tr>
                  <th className="px-4 py-2.5">Phân loại</th>
                  <th className="px-4 py-2.5">SKU</th>
                  <th className="px-4 py-2.5">Giá bán</th>
                  <th className="px-4 py-2.5">Tồn kho</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {variantRows.map((r) => (
                  <tr key={r.key}>
                    <td className="px-4 py-2 font-medium text-slate-800">{r.label}</td>
                    <td className="px-4 py-2 font-mono text-slate-600">{r.sku}</td>
                    <td className="px-4 py-2 font-semibold text-slate-900">
                      {formatCurrency(r.price)}
                    </td>
                    <td className="px-4 py-2 text-slate-700">{r.initialStock}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          {publishLog.length > 0 && (
            <div className="rounded-xl bg-slate-900 p-4 font-mono text-xs text-emerald-300">
              {publishLog.map((line, i) => (
                <div key={i}>{line}</div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* Footer Navigation */}
      <div className="flex items-center justify-between">
        <button
          type="button"
          disabled={step === 1 || publishing}
          onClick={() => setStep((s) => Math.max(1, s - 1))}
          className="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-4 py-2.5 text-sm font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-40"
        >
          <ChevronLeft className="h-4 w-4" />
          Quay lại
        </button>

        {step < 4 ? (
          <button
            type="button"
            onClick={() => {
              if (step === 1 && !name.trim()) {
                setError('Vui lòng nhập tên sản phẩm trước khi tiếp tục.');
                return;
              }
              setError(null);
              setStep((s) => Math.min(4, s + 1));
            }}
            className="inline-flex items-center gap-1.5 rounded-xl bg-indigo-600 px-5 py-2.5 text-sm font-semibold text-white shadow-sm hover:bg-indigo-700"
          >
            Tiếp tục
            <ChevronRight className="h-4 w-4" />
          </button>
        ) : (
          <button
            type="button"
            disabled={publishing}
            onClick={handlePublish}
            className="inline-flex items-center gap-2 rounded-xl bg-emerald-600 px-6 py-2.5 text-sm font-semibold text-white shadow-sm hover:bg-emerald-700 disabled:opacity-60"
          >
            {publishing ? (
              <>
                <Loader2 className="h-4 w-4 animate-spin" />
                Đang xuất bản...
              </>
            ) : (
              <>
                <PackageCheck className="h-4 w-4" />
                Xác nhận & Đăng bán
              </>
            )}
          </button>
        )}
      </div>
    </div>
  );
};
