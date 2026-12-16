import React, { useState } from 'react';
import { Store, ArrowRight, Loader2, ShieldCheck, Layers, Zap } from 'lucide-react';
import { api, ApiError } from '../api/client';

interface AuthPageProps {
  onSuccess: () => void;
}

export const AuthPage: React.FC<AuthPageProps> = ({ onSuccess }) => {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [phoneNumber, setPhoneNumber] = useState('');
  const [password, setPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setLoading(true);
    try {
      if (mode === 'login') {
        await api.login(email.trim(), password);
      } else {
        await api.register({
          name: name.trim(),
          email: email.trim(),
          phone_number: phoneNumber.trim(),
          password,
        });
      }
      onSuccess();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Không thể kết nối tới máy chủ');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="flex min-h-screen bg-slate-50">
      {/* Left Brand Panel */}
      <div className="relative hidden w-1/2 flex-col justify-between overflow-hidden bg-slate-900 p-12 text-white lg:flex">
        <div className="pointer-events-none absolute -top-24 -left-24 h-96 w-96 rounded-full bg-indigo-600/30 blur-3xl" />
        <div className="pointer-events-none absolute -right-24 -bottom-24 h-96 w-96 rounded-full bg-violet-600/20 blur-3xl" />

        <div className="relative flex items-center gap-3">
          <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-indigo-600 shadow-lg shadow-indigo-600/40">
            <Store className="h-6 w-6 text-white" />
          </div>
          <div>
            <div className="text-lg font-bold tracking-tight">Seller Center</div>
            <div className="text-xs text-slate-400">E-Commerce Microservice Platform</div>
          </div>
        </div>

        <div className="relative space-y-8">
          <h1 className="text-4xl leading-tight font-bold tracking-tight">
            Đưa sản phẩm lên sàn <br />
            <span className="text-indigo-400">nhanh chóng & trực quan.</span>
          </h1>
          <p className="max-w-md text-base leading-relaxed text-slate-300">
            Quản lý danh mục, tạo biến thể tự động theo ma trận phân loại, cập nhật tồn kho
            theo thời gian thực và theo dõi doanh thu ví người bán tại một nơi duy nhất.
          </p>

          <div className="grid gap-4 pt-2">
            <div className="flex items-start gap-3.5">
              <div className="rounded-lg bg-slate-800 p-2 text-indigo-400">
                <Layers className="h-5 w-5" />
              </div>
              <div>
                <div className="text-sm font-semibold">Tạo ma trận biến thể tự động</div>
                <div className="text-xs text-slate-400">
                  Sinh hàng loạt SKU từ Màu sắc, Kích cỡ và thiết lập giá/tồn kho đồng loạt.
                </div>
              </div>
            </div>
            <div className="flex items-start gap-3.5">
              <div className="rounded-lg bg-slate-800 p-2 text-emerald-400">
                <Zap className="h-5 w-5" />
              </div>
              <div>
                <div className="text-sm font-semibold">Đồng bộ kho & Saga tức thời</div>
                <div className="text-xs text-slate-400">
                  Tồn kho cập nhật trực tiếp qua Inventory gRPC và Debezium CDC.
                </div>
              </div>
            </div>
            <div className="flex items-start gap-3.5">
              <div className="rounded-lg bg-slate-800 p-2 text-amber-400">
                <ShieldCheck className="h-5 w-5" />
              </div>
              <div>
                <div className="text-sm font-semibold">Ví người bán minh bạch</div>
                <div className="text-xs text-slate-400">
                  Theo dõi số dư khả dụng, tiền chờ xử lý và lịch sử thanh toán từng đơn hàng.
                </div>
              </div>
            </div>
          </div>
        </div>

        <div className="relative text-xs text-slate-500">
          API Gateway: <code className="text-slate-300">localhost:3000</code>
        </div>
      </div>

      {/* Right Form Panel */}
      <div className="flex flex-1 items-center justify-center p-6 sm:p-12">
        <div className="w-full max-w-md">
          <div className="mb-8 flex items-center gap-3 lg:hidden">
            <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-indigo-600 text-white">
              <Store className="h-5 w-5" />
            </div>
            <span className="text-lg font-bold text-slate-900">Seller Center</span>
          </div>

          <div className="rounded-2xl border border-slate-200 bg-white p-8 shadow-sm">
            <div className="mb-6">
              <h2 className="text-2xl font-bold tracking-tight text-slate-900">
                {mode === 'login' ? 'Đăng nhập Kênh Người Bán' : 'Tạo tài khoản Người Bán'}
              </h2>
              <p className="mt-1.5 text-sm text-slate-500">
                {mode === 'login'
                  ? 'Sử dụng tài khoản sàn để quản lý gian hàng của bạn.'
                  : 'Đăng ký nhanh để bắt đầu đăng bán sản phẩm.'}
              </p>
            </div>

            <div className="mb-6 grid grid-cols-2 rounded-xl bg-slate-100 p-1">
              <button
                type="button"
                onClick={() => {
                  setMode('login');
                  setError(null);
                }}
                className={`rounded-lg py-2 text-sm font-medium transition ${
                  mode === 'login'
                    ? 'bg-white text-slate-900 shadow-xs'
                    : 'text-slate-500 hover:text-slate-700'
                }`}
              >
                Đăng nhập
              </button>
              <button
                type="button"
                onClick={() => {
                  setMode('register');
                  setError(null);
                }}
                className={`rounded-lg py-2 text-sm font-medium transition ${
                  mode === 'register'
                    ? 'bg-white text-slate-900 shadow-xs'
                    : 'text-slate-500 hover:text-slate-700'
                }`}
              >
                Đăng ký
              </button>
            </div>

            {error && (
              <div className="mb-5 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
                {error}
              </div>
            )}

            <form onSubmit={handleSubmit} className="space-y-4">
              {mode === 'register' && (
                <>
                  <div>
                    <label className="mb-1.5 block text-xs font-semibold tracking-wide text-slate-600 uppercase">
                      Tên hiển thị / Tên shop
                    </label>
                    <input
                      type="text"
                      required
                      value={name}
                      onChange={(e) => setName(e.target.value)}
                      placeholder="VD: TechGear Official"
                      className="w-full rounded-xl border border-slate-200 px-3.5 py-2.5 text-sm text-slate-900 transition outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-500/20"
                    />
                  </div>
                  <div>
                    <label className="mb-1.5 block text-xs font-semibold tracking-wide text-slate-600 uppercase">
                      Số điện thoại
                    </label>
                    <input
                      type="tel"
                      required
                      value={phoneNumber}
                      onChange={(e) => setPhoneNumber(e.target.value)}
                      placeholder="0901234567"
                      className="w-full rounded-xl border border-slate-200 px-3.5 py-2.5 text-sm text-slate-900 transition outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-500/20"
                    />
                  </div>
                </>
              )}

              <div>
                <label className="mb-1.5 block text-xs font-semibold tracking-wide text-slate-600 uppercase">
                  Email
                </label>
                <input
                  type="email"
                  required
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="seller@example.com"
                  className="w-full rounded-xl border border-slate-200 px-3.5 py-2.5 text-sm text-slate-900 transition outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-500/20"
                />
              </div>

              <div>
                <label className="mb-1.5 block text-xs font-semibold tracking-wide text-slate-600 uppercase">
                  Mật khẩu
                </label>
                <input
                  type="password"
                  required
                  minLength={6}
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="••••••••"
                  className="w-full rounded-xl border border-slate-200 px-3.5 py-2.5 text-sm text-slate-900 transition outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-500/20"
                />
              </div>

              <button
                type="submit"
                disabled={loading}
                className="mt-2 flex w-full items-center justify-center gap-2 rounded-xl bg-indigo-600 px-4 py-3 text-sm font-semibold text-white shadow-sm shadow-indigo-600/20 transition hover:bg-indigo-700 disabled:opacity-60"
              >
                {loading ? (
                  <Loader2 className="h-4 w-4 animate-spin" />
                ) : (
                  <>
                    {mode === 'login' ? 'Đăng nhập' : 'Tạo tài khoản'}
                    <ArrowRight className="h-4 w-4" />
                  </>
                )}
              </button>
            </form>
          </div>
        </div>
      </div>
    </div>
  );
};
