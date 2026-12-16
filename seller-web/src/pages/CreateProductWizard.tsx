import React, { useEffect, useMemo, useState } from 'react';
import {
  Check,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  ImagePlus,
  Layers,
  Link2,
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
  serverId?: string;
  value: string;
  mediaUrl: string;
}

interface DraftOptionType {
  localId: string;
  serverId?: string;
  name: string;
  values: DraftOptionValue[];
}

interface DraftVariantRow {
  key: string;
  label: string;
  optionValueServerIds: string[];
  sku: string;
  price: number;
  initialStock: number;
  mediaUrl: string;
}

interface CreateProductWizardProps {
  draftProductId?: string;
  onNavigate: (route: NavRoute) => void;
}

const STEPS = [
  { id: 1, title: 'Tạo nháp sản phẩm' },
  { id: 2, title: 'Lưu phân loại & ảnh' },
  { id: 3, title: 'Tạo biến thể & kho' },
  { id: 4, title: 'Hoàn tất mở bán' },
];

const SAMPLE_LIVE_URLS = [
  'https://images.unsplash.com/photo-1521572163474-6864f9cf17ab?auto=format&fit=crop&w=800&q=80',
  'https://images.unsplash.com/photo-1583743814966-8936f5b7be1a?auto=format&fit=crop&w=800&q=80',
  'https://images.unsplash.com/photo-1576566588028-4147f3842f27?auto=format&fit=crop&w=800&q=80',
  'https://images.unsplash.com/photo-1503342217505-b0a15ec3261c?auto=format&fit=crop&w=800&q=80',
];

function uid(): string {
  return Math.random().toString(36).slice(2, 10);
}

function isLiveHttpUrl(raw: string): boolean {
  const trimmed = raw.trim();
  if (!trimmed) return false;
  try {
    const parsed = new URL(trimmed);
    if (parsed.protocol !== 'https:' && parsed.protocol !== 'http:') {
      return false;
    }
    const host = parsed.hostname.toLowerCase();
    if (
      host === 'localhost' ||
      host === '127.0.0.1' ||
      host === '0.0.0.0' ||
      host === '::1' ||
      host.endsWith('.local') ||
      host.startsWith('192.168.') ||
      host.startsWith('10.') ||
      /^172\.(1[6-9]|2\d|3[0-1])\./.test(host)
    ) {
      return false;
    }
    return true;
  } catch {
    return false;
  }
}

export const CreateProductWizard: React.FC<CreateProductWizardProps> = ({
  draftProductId,
  onNavigate,
}) => {
  const [step, setStep] = useState(1);
  const [loadingDraft, setLoadingDraft] = useState(Boolean(draftProductId));
  const [savingStep, setSavingStep] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // Persisted product ID once Step 1 completes (or loaded from draftProductId)
  const [productId, setProductId] = useState<string | null>(draftProductId ?? null);

  // Step 1
  const [name, setName] = useState('');
  const [brand, setBrand] = useState('');
  const [description, setDescription] = useState('');
  const [mediaUrlInput, setMediaUrlInput] = useState('');
  const [mediaUrls, setMediaUrls] = useState<string[]>([]);
  const [sampleIndex, setSampleIndex] = useState(0);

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
  const [createdVariantsCount, setCreatedVariantsCount] = useState(0);

  // Load existing draft if resuming
  useEffect(() => {
    if (!draftProductId) return;
    let active = true;
    (async () => {
      try {
        const detail = await api.getProductDetail(draftProductId);
        if (!active) return;
        setProductId(detail.id);
        setName(detail.name);
        setBrand(detail.brand);
        setDescription(detail.description);
        setMediaUrls(detail.mediaUrls);

        if (detail.optionTypes.length > 0) {
          setOptionTypes(
            detail.optionTypes.map((ot) => ({
              localId: ot.id,
              serverId: ot.id,
              name: ot.name,
              values: ot.optionValues.map((ov) => ({
                localId: ov.id,
                serverId: ov.id,
                value: ov.value,
                mediaUrl: ov.mediaUrl || '',
              })),
            }))
          );
          setStep(3);
        } else {
          setStep(2);
        }
      } catch (err) {
        if (active) {
          setError(err instanceof ApiError ? err.message : 'Không thể tải bản nháp sản phẩm');
        }
      } finally {
        if (active) setLoadingDraft(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [draftProductId]);

  const addMediaUrl = (rawUrl?: string) => {
    const candidate = (rawUrl ?? mediaUrlInput).trim();
    if (!candidate) return;
    if (!isLiveHttpUrl(candidate)) {
      setError('Vui lòng nhập URL ảnh công khai hợp lệ (https://...), không dùng URL local.');
      return;
    }
    setError(null);
    if (!mediaUrls.includes(candidate)) {
      setMediaUrls((prev) => [...prev, candidate]);
    }
    setMediaUrlInput('');
  };

  const handleLoadSampleProductImage = () => {
    const url = SAMPLE_LIVE_URLS[sampleIndex % SAMPLE_LIVE_URLS.length];
    setSampleIndex((i) => i + 1);
    setMediaUrlInput(url);
    setError(null);
    if (!mediaUrls.includes(url)) {
      setMediaUrls((prev) => [...prev, url]);
    }
  };

  // Step 1 -> Call POST /products immediately to save draft
  const handleSaveStep1 = async () => {
    if (!name.trim()) {
      setError('Vui lòng nhập tên sản phẩm.');
      return;
    }
    for (const url of mediaUrls) {
      if (!isLiveHttpUrl(url)) {
        setError(`URL ảnh sản phẩm không hợp lệ (không dùng local URL): ${url}`);
        return;
      }
    }

    if (productId) {
      setError(null);
      setStep(2);
      return;
    }

    setError(null);
    setSavingStep(true);
    try {
      const created = await api.createProduct({
        name: name.trim(),
        brand: brand.trim() || 'Generic',
        description: description.trim() || name.trim(),
        media_urls: mediaUrls,
      });
      setProductId(created.id);
      setStep(2);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Không thể tạo bản nháp sản phẩm');
    } finally {
      setSavingStep(false);
    }
  };

  // Step 2 -> Call POST option-types & option-values immediately
  const handleSaveStep2 = async (skipOptions = false) => {
    if (!productId) {
      setError('Chưa có ID sản phẩm nháp. Vui lòng hoàn thành Bước 1.');
      return;
    }

    if (skipOptions) {
      setOptionTypes([]);
      setError(null);
      setStep(3);
      return;
    }

    const cleaned = optionTypes
      .map((ot) => ({
        ...ot,
        name: ot.name.trim(),
        values: ot.values.filter((v) => v.value.trim() !== ''),
      }))
      .filter((ot) => ot.name !== '' && ot.values.length > 0);

    for (const ot of cleaned) {
      for (const ov of ot.values) {
        if (ov.mediaUrl.trim() && !isLiveHttpUrl(ov.mediaUrl.trim())) {
          setError(
            `Ảnh cho giá trị "${ov.value}" phải là URL công khai (https://...), không dùng URL local.`
          );
          return;
        }
      }
    }

    setError(null);
    setSavingStep(true);
    try {
      const updatedTypes: DraftOptionType[] = [];

      for (let i = 0; i < cleaned.length; i++) {
        const ot = cleaned[i];
        let otServerId = ot.serverId;
        if (!otServerId) {
          const createdOt = await api.createOptionType(productId, {
            name: ot.name,
            display_order: i + 1,
          });
          otServerId = createdOt.id;
        }

        const updatedValues: DraftOptionValue[] = [];
        for (let j = 0; j < ot.values.length; j++) {
          const ov = ot.values[j];
          let ovServerId = ov.serverId;
          if (!ovServerId) {
            const createdOv = await api.createOptionValue(otServerId, {
              value: ov.value.trim(),
              media_url: ov.mediaUrl.trim() || null,
              display_order: j + 1,
            });
            ovServerId = createdOv.id;
          }
          updatedValues.push({
            ...ov,
            serverId: ovServerId,
          });
        }

        updatedTypes.push({
          ...ot,
          serverId: otServerId,
          values: updatedValues,
        });
      }

      setOptionTypes(updatedTypes);
      setStep(3);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Không thể lưu phân loại sản phẩm');
    } finally {
      setSavingStep(false);
    }
  };

  const savedOptionTypes = useMemo(
    () =>
      optionTypes.filter(
        (ot) => ot.serverId && ot.values.some((v) => Boolean(v.serverId))
      ),
    [optionTypes]
  );

  const variantRows: DraftVariantRow[] = useMemo(() => {
    const baseSku = slugifySku(name || 'PROD') || 'PROD';
    if (savedOptionTypes.length === 0) {
      const key = 'default';
      const ov = variantOverrides[key] ?? {};
      return [
        {
          key,
          label: 'Mặc định',
          optionValueServerIds: [],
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

    for (const ot of savedOptionTypes) {
      const next: typeof combos = [];
      for (const combo of combos) {
        for (const val of ot.values) {
          if (!val.serverId) continue;
          next.push({
            labels: [...combo.labels, val.value.trim()],
            ids: [...combo.ids, val.serverId],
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
        optionValueServerIds: c.ids,
        sku: ov.sku ?? `${baseSku}-${skuSuffix}`,
        price: ov.price ?? 250000,
        initialStock: ov.initialStock ?? 50,
        mediaUrl: ov.mediaUrl ?? (c.mediaUrl || mediaUrls[0] || ''),
      };
    });
  }, [name, savedOptionTypes, variantOverrides, mediaUrls]);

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

  // Step 3 -> Call POST /variants & POST /inventory/adjust immediately
  const handleSaveStep3 = async () => {
    if (!productId) return;
    for (const row of variantRows) {
      if (!row.sku.trim()) {
        setError(`SKU không được để trống cho phân loại "${row.label}".`);
        return;
      }
      if (!Number.isFinite(row.price) || row.price <= 0) {
        setError(`Giá bán phải lớn hơn 0 cho SKU "${row.sku}".`);
        return;
      }
      if (row.mediaUrl.trim() && !isLiveHttpUrl(row.mediaUrl.trim())) {
        setError(`URL ảnh của SKU "${row.sku}" phải là URL công khai (https://...).`);
        return;
      }
    }

    setError(null);
    setSavingStep(true);
    try {
      let count = 0;
      for (const row of variantRows) {
        const createdVar = await api.createVariant(productId, {
          sku: row.sku.trim(),
          price: Number(row.price),
          media_url: row.mediaUrl.trim() || null,
          options: row.optionValueServerIds,
        });
        if (row.initialStock > 0) {
          await api.adjustStock({
            variant_id: createdVar.id,
            quantity_delta: row.initialStock,
            reason: `Initial stock for ${row.sku.trim()}`,
          });
        }
        count += 1;
      }
      setCreatedVariantsCount(count);
      setStep(4);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Không thể tạo biến thể và tồn kho');
    } finally {
      setSavingStep(false);
    }
  };

  if (loadingDraft) {
    return (
      <div className="flex min-h-[320px] items-center justify-center rounded-2xl border border-slate-200 bg-white">
        <Loader2 className="h-6 w-6 animate-spin text-indigo-600" />
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-5xl space-y-6">
      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
        <div>
          <div className="flex items-center gap-2.5">
            <h1 className="text-2xl font-bold tracking-tight text-slate-900">
              {draftProductId ? 'Hoàn thiện bản nháp sản phẩm' : 'Đăng sản phẩm mới'}
            </h1>
            {productId && step < 4 && (
              <span className="inline-flex items-center gap-1 rounded-full bg-emerald-50 px-2.5 py-1 text-xs font-semibold text-emerald-700">
                <CheckCircle2 className="h-3.5 w-3.5" />
                Đã lưu nháp
              </span>
            )}
          </div>
          <p className="mt-1 text-sm text-slate-500">
            Mỗi bước sẽ được lưu trực tiếp lên hệ thống — bạn có thể tạm dừng và quay lại hoàn
            thiện bản nháp bất cứ lúc nào.
          </p>
        </div>
        <button
          type="button"
          onClick={() => onNavigate({ name: 'products' })}
          className="self-start text-sm font-medium text-slate-500 hover:text-slate-800"
        >
          Về danh sách
        </button>
      </div>

      {/* Stepper */}
      <div className="grid grid-cols-2 gap-3 rounded-2xl border border-slate-200/80 bg-white p-4 shadow-2xs sm:grid-cols-4">
        {STEPS.map((s) => {
          const done = step > s.id;
          const active = step === s.id;
          return (
            <div
              key={s.id}
              className={`flex items-center gap-3 rounded-xl px-3 py-2.5 ${
                active
                  ? 'bg-indigo-50 text-indigo-700 ring-1 ring-indigo-200'
                  : done
                    ? 'text-emerald-700'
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
            </div>
          );
        })}
      </div>

      {error && (
        <div className="rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
          {error}
        </div>
      )}

      {/* STEP 1: Create Draft Product */}
      {step === 1 && (
        <div className="grid gap-6 lg:grid-cols-3">
          <div className="space-y-5 rounded-2xl border border-slate-200/80 bg-white p-6 shadow-2xs lg:col-span-2">
            <div>
              <label className="mb-1.5 block text-xs font-semibold text-slate-600 uppercase">
                Tên sản phẩm *
              </label>
              <input
                type="text"
                disabled={Boolean(productId)}
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="VD: Áo Thun Cotton Oversize Essential"
                className="w-full rounded-xl border border-slate-200 px-3.5 py-2.5 text-sm outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-500/20 disabled:bg-slate-50 disabled:text-slate-500"
              />
            </div>

            <div>
              <label className="mb-1.5 block text-xs font-semibold text-slate-600 uppercase">
                Thương hiệu
              </label>
              <input
                type="text"
                disabled={Boolean(productId)}
                value={brand}
                onChange={(e) => setBrand(e.target.value)}
                placeholder="VD: LocalBrand Studio"
                className="w-full rounded-xl border border-slate-200 px-3.5 py-2.5 text-sm outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-500/20 disabled:bg-slate-50 disabled:text-slate-500"
              />
            </div>

            <div>
              <label className="mb-1.5 block text-xs font-semibold text-slate-600 uppercase">
                Mô tả chi tiết
              </label>
              <textarea
                rows={4}
                disabled={Boolean(productId)}
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                placeholder="Chất liệu, form dáng, hướng dẫn bảo quản..."
                className="w-full rounded-xl border border-slate-200 px-3.5 py-2.5 text-sm outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-500/20 disabled:bg-slate-50 disabled:text-slate-500"
              />
            </div>
          </div>

          <div className="space-y-4 rounded-2xl border border-slate-200/80 bg-white p-6 shadow-2xs">
            <div className="flex items-center justify-between">
              <label className="text-xs font-semibold text-slate-600 uppercase">
                Hình ảnh sản phẩm (Live URL)
              </label>
              {!productId && (
                <button
                  type="button"
                  onClick={handleLoadSampleProductImage}
                  className="text-xs font-semibold text-indigo-600 hover:text-indigo-700"
                >
                  + Tải URL ảnh mẫu
                </button>
              )}
            </div>

            {!productId && (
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
                  placeholder="https://images.unsplash.com/..."
                  className="min-w-0 flex-1 rounded-xl border border-slate-200 px-3 py-2 text-xs outline-none focus:border-indigo-500"
                />
                <button
                  type="button"
                  onClick={() => addMediaUrl()}
                  className="rounded-xl bg-slate-900 px-3 py-2 text-xs font-semibold text-white hover:bg-slate-800"
                >
                  Thêm
                </button>
              </div>
            )}

            {mediaUrls.length === 0 ? (
              <div className="flex h-44 flex-col items-center justify-center rounded-xl border border-dashed border-slate-200 bg-slate-50 text-slate-400">
                <ImagePlus className="h-8 w-8" />
                <span className="mt-2 text-xs">Chưa có URL ảnh công khai</span>
              </div>
            ) : (
              <div className="space-y-2.5">
                <div className="grid grid-cols-2 gap-2.5">
                  {mediaUrls.map((url, idx) => (
                    <div
                      key={url}
                      className="group relative aspect-square overflow-hidden rounded-xl border border-slate-200 bg-slate-100"
                    >
                      <img src={url} alt="" className="h-full w-full object-cover" />
                      {!productId && (
                        <button
                          type="button"
                          onClick={() => setMediaUrls(mediaUrls.filter((_, i) => i !== idx))}
                          className="absolute top-1.5 right-1.5 rounded-lg bg-slate-900/75 p-1 text-white opacity-0 transition group-hover:opacity-100"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      )}
                    </div>
                  ))}
                </div>
                <div className="space-y-1">
                  {mediaUrls.map((url) => (
                    <div
                      key={url}
                      className="flex items-center gap-1.5 truncate rounded-lg bg-slate-50 px-2.5 py-1 text-[11px] text-slate-600"
                    >
                      <Link2 className="h-3 w-3 shrink-0 text-indigo-500" />
                      <span className="truncate">{url}</span>
                    </div>
                  ))}
                </div>
              </div>
            )}
          </div>
        </div>
      )}

      {/* STEP 2: Option Types & Option Values (with image URL support) */}
      {step === 2 && (
        <div className="space-y-4 rounded-2xl border border-slate-200/80 bg-white p-6 shadow-2xs">
          <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
            <div>
              <h2 className="flex items-center gap-2 text-base font-semibold text-slate-900">
                <Layers className="h-4.5 w-4.5 text-indigo-600" />
                Nhóm phân loại & Ảnh giá trị phân loại
              </h2>
              <p className="mt-0.5 text-xs text-slate-500">
                Mỗi giá trị (VD: Đen, Trắng) có thể gắn thêm URL ảnh công khai riêng để hiển thị cho
                biến thể.
              </p>
            </div>
            <div className="flex items-center gap-2">
              <button
                type="button"
                disabled={savingStep}
                onClick={() => handleSaveStep2(true)}
                className="rounded-xl border border-slate-200 px-3.5 py-2 text-xs font-semibold text-slate-600 hover:bg-slate-50"
              >
                Bỏ qua phân loại
              </button>
              <button
                type="button"
                onClick={() =>
                  setOptionTypes([
                    ...optionTypes,
                    {
                      localId: uid(),
                      name: '',
                      values: [{ localId: uid(), value: '', mediaUrl: '' }],
                    },
                  ])
                }
                className="inline-flex items-center gap-1.5 rounded-xl border border-indigo-200 bg-indigo-50 px-3.5 py-2 text-xs font-semibold text-indigo-700 hover:bg-indigo-100"
              >
                <Plus className="h-4 w-4" />
                Thêm nhóm
              </button>
            </div>
          </div>

          <div className="space-y-4">
            {optionTypes.map((ot, otIdx) => {
              const otSaved = Boolean(ot.serverId);
              return (
                <div
                  key={ot.localId}
                  className="rounded-xl border border-slate-200 bg-slate-50/70 p-4"
                >
                  <div className="flex items-center gap-3">
                    <input
                      type="text"
                      disabled={otSaved}
                      value={ot.name}
                      onChange={(e) => {
                        const next = [...optionTypes];
                        next[otIdx].name = e.target.value;
                        setOptionTypes(next);
                      }}
                      placeholder="Tên nhóm (VD: Màu sắc)"
                      className="w-full max-w-xs rounded-xl border border-slate-200 bg-white px-3 py-2 text-sm font-medium outline-none focus:border-indigo-500 disabled:bg-slate-100 disabled:text-slate-500"
                    />
                    {otSaved ? (
                      <span className="rounded-full bg-emerald-50 px-2.5 py-0.5 text-[11px] font-semibold text-emerald-700">
                        Đã lưu
                      </span>
                    ) : (
                      <button
                        type="button"
                        onClick={() =>
                          setOptionTypes(optionTypes.filter((_, idx) => idx !== otIdx))
                        }
                        className="ml-auto rounded-lg p-2 text-slate-400 hover:bg-rose-50 hover:text-rose-600"
                      >
                        <Trash2 className="h-4 w-4" />
                      </button>
                    )}
                  </div>

                  <div className="mt-3 space-y-2.5">
                    {ot.values.map((ov, ovIdx) => {
                      const ovSaved = Boolean(ov.serverId);
                      return (
                        <div
                          key={ov.localId}
                          className="flex flex-wrap items-center gap-2.5 rounded-xl border border-slate-200 bg-white p-2.5"
                        >
                          <div className="h-9 w-9 shrink-0 overflow-hidden rounded-lg border border-slate-200 bg-slate-100">
                            {ov.mediaUrl && isLiveHttpUrl(ov.mediaUrl) ? (
                              <img
                                src={ov.mediaUrl}
                                alt={ov.value}
                                className="h-full w-full object-cover"
                              />
                            ) : (
                              <div className="flex h-full w-full items-center justify-center text-slate-300">
                                <ImagePlus className="h-4 w-4" />
                              </div>
                            )}
                          </div>

                          <input
                            type="text"
                            disabled={ovSaved}
                            value={ov.value}
                            onChange={(e) => {
                              const next = [...optionTypes];
                              next[otIdx].values[ovIdx].value = e.target.value;
                              setOptionTypes(next);
                            }}
                            placeholder="Giá trị (VD: Đen)"
                            className="w-36 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs font-medium text-slate-800 outline-none focus:border-indigo-500 disabled:bg-slate-100"
                          />

                          <input
                            type="url"
                            disabled={ovSaved}
                            value={ov.mediaUrl}
                            onChange={(e) => {
                              const next = [...optionTypes];
                              next[otIdx].values[ovIdx].mediaUrl = e.target.value;
                              setOptionTypes(next);
                            }}
                            placeholder="URL ảnh công khai (tùy chọn, https://...)"
                            className="min-w-[200px] flex-1 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs text-slate-700 outline-none focus:border-indigo-500 disabled:bg-slate-100"
                          />

                          {!ovSaved && (
                            <button
                              type="button"
                              onClick={() => {
                                const next = [...optionTypes];
                                next[otIdx].values[ovIdx].mediaUrl =
                                  SAMPLE_LIVE_URLS[(otIdx + ovIdx) % SAMPLE_LIVE_URLS.length];
                                setOptionTypes(next);
                              }}
                              className="rounded-lg bg-indigo-50 px-2.5 py-1.5 text-[11px] font-semibold text-indigo-700 hover:bg-indigo-100"
                            >
                              + Ảnh mẫu
                            </button>
                          )}

                          {ovSaved ? (
                            <span className="rounded-full bg-emerald-50 px-2 py-0.5 text-[11px] font-semibold text-emerald-700">
                              Đã lưu
                            </span>
                          ) : (
                            <button
                              type="button"
                              onClick={() => {
                                const next = [...optionTypes];
                                next[otIdx].values = next[otIdx].values.filter(
                                  (_, i) => i !== ovIdx
                                );
                                setOptionTypes(next);
                              }}
                              className="rounded-lg p-1.5 text-slate-400 hover:bg-rose-50 hover:text-rose-600"
                            >
                              <Trash2 className="h-3.5 w-3.5" />
                            </button>
                          )}
                        </div>
                      );
                    })}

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
              );
            })}
          </div>
        </div>
      )}

      {/* STEP 3: Variant Matrix & Initial Stock */}
      {step === 3 && (
        <div className="space-y-4 rounded-2xl border border-slate-200/80 bg-white p-6 shadow-2xs">
          <div className="flex flex-col justify-between gap-4 border-b border-slate-100 pb-4 lg:flex-row lg:items-center">
            <div>
              <h2 className="flex items-center gap-2 text-base font-semibold text-slate-900">
                <Sparkles className="h-4.5 w-4.5 text-indigo-600" />
                Tạo biến thể & Nhập tồn kho ({variantRows.length} SKU)
              </h2>
              <p className="mt-0.5 text-xs text-slate-500">
                Các biến thể được sinh tự động từ phân loại đã lưu. Nhấn hoàn tất để tạo SKU và
                cập nhật kho.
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
                  <th className="px-4 py-3">URL Ảnh biến thể</th>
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
                        className="w-40 rounded-lg border border-slate-200 px-2.5 py-1.5 font-mono text-xs outline-none focus:border-indigo-500"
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
                        className="w-28 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs outline-none focus:border-indigo-500"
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
                    <td className="px-4 py-3">
                      <div className="flex items-center gap-2">
                        {row.mediaUrl && isLiveHttpUrl(row.mediaUrl) && (
                          <img
                            src={row.mediaUrl}
                            alt=""
                            className="h-7 w-7 shrink-0 rounded border border-slate-200 object-cover"
                          />
                        )}
                        <input
                          type="url"
                          value={row.mediaUrl}
                          onChange={(e) =>
                            setVariantOverrides({
                              ...variantOverrides,
                              [row.key]: {
                                ...variantOverrides[row.key],
                                mediaUrl: e.target.value,
                              },
                            })
                          }
                          placeholder="https://..."
                          className="w-48 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs outline-none focus:border-indigo-500"
                        />
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* STEP 4: Completed */}
      {step === 4 && productId && (
        <div className="mx-auto max-w-xl rounded-2xl border border-emerald-200 bg-white p-10 text-center shadow-sm">
          <div className="mx-auto flex h-16 w-16 items-center justify-center rounded-2xl bg-emerald-50 text-emerald-600">
            <PackageCheck className="h-8 w-8" />
          </div>
          <h2 className="mt-5 text-2xl font-bold text-slate-900">Đăng sản phẩm thành công!</h2>
          <p className="mt-2 text-sm text-slate-600">
            Sản phẩm <span className="font-semibold text-slate-900">{name}</span> với{' '}
            <span className="font-semibold text-indigo-600">{createdVariantsCount} biến thể</span>{' '}
            ({formatCurrency(variantRows[0]?.price ?? 0)}+) đã được kích hoạt mở bán.
          </p>

          <div className="mt-7 flex flex-col justify-center gap-3 sm:flex-row">
            <button
              type="button"
              onClick={() => onNavigate({ name: 'product-detail', productId })}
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
      )}

      {/* Footer Navigation */}
      {step < 4 && (
        <div className="flex items-center justify-between">
          <button
            type="button"
            disabled={step === 1 || savingStep}
            onClick={() => setStep((s) => Math.max(1, s - 1))}
            className="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-4 py-2.5 text-sm font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-40"
          >
            <ChevronLeft className="h-4 w-4" />
            Quay lại
          </button>

          {step === 1 && (
            <button
              type="button"
              disabled={savingStep}
              onClick={handleSaveStep1}
              className="inline-flex items-center gap-2 rounded-xl bg-indigo-600 px-5 py-2.5 text-sm font-semibold text-white shadow-sm hover:bg-indigo-700 disabled:opacity-60"
            >
              {savingStep ? (
                <>
                  <Loader2 className="h-4 w-4 animate-spin" />
                  Đang lưu nháp...
                </>
              ) : (
                <>
                  {productId ? 'Tiếp tục bước 2' : 'Lưu nháp & Tiếp tục'}
                  <ChevronRight className="h-4 w-4" />
                </>
              )}
            </button>
          )}

          {step === 2 && (
            <button
              type="button"
              disabled={savingStep}
              onClick={() => handleSaveStep2(false)}
              className="inline-flex items-center gap-2 rounded-xl bg-indigo-600 px-5 py-2.5 text-sm font-semibold text-white shadow-sm hover:bg-indigo-700 disabled:opacity-60"
            >
              {savingStep ? (
                <>
                  <Loader2 className="h-4 w-4 animate-spin" />
                  Đang lưu phân loại...
                </>
              ) : (
                <>
                  Lưu phân loại & Tiếp tục
                  <ChevronRight className="h-4 w-4" />
                </>
              )}
            </button>
          )}

          {step === 3 && (
            <button
              type="button"
              disabled={savingStep}
              onClick={handleSaveStep3}
              className="inline-flex items-center gap-2 rounded-xl bg-emerald-600 px-6 py-2.5 text-sm font-semibold text-white shadow-sm hover:bg-emerald-700 disabled:opacity-60"
            >
              {savingStep ? (
                <>
                  <Loader2 className="h-4 w-4 animate-spin" />
                  Đang tạo biến thể & kho...
                </>
              ) : (
                <>
                  <PackageCheck className="h-4 w-4" />
                  Tạo biến thể & Mở bán
                </>
              )}
            </button>
          )}
        </div>
      )}
    </div>
  );
};
