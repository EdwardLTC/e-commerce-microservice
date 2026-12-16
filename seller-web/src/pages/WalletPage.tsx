import React, { useEffect, useState } from 'react';
import { Wallet, ArrowDownLeft, ArrowUpRight, Clock, RefreshCw } from 'lucide-react';
import { api, ApiError } from '../api/client';
import type { WalletSummary, WalletTransaction } from '../types';
import { formatCurrency, formatDateTime } from '../utils/format';

export const WalletPage: React.FC = () => {
  const [wallet, setWallet] = useState<WalletSummary | null>(null);
  const [transactions, setTransactions] = useState<WalletTransaction[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const loadWallet = async () => {
    setLoading(true);
    setError(null);
    try {
      const [w, tx] = await Promise.all([api.getWallet(), api.getWalletTransactions(1, 30)]);
      setWallet(w);
      setTransactions(tx.transactions);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Không thể tải thông tin ví');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadWallet();
  }, []);

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Ví & Doanh thu</h1>
          <p className="mt-1 text-sm text-slate-500">
            Theo dõi số dư ví người bán và lịch sử giải ngân từ đơn hàng.
          </p>
        </div>
        <button
          type="button"
          onClick={loadWallet}
          className="inline-flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-3.5 py-2.5 text-sm font-medium text-slate-700 hover:bg-slate-50"
        >
          <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} />
          Làm mới
        </button>
      </div>

      {error && (
        <div className="rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
          {error}
        </div>
      )}

      <div className="grid gap-4 sm:grid-cols-2">
        <div className="rounded-2xl bg-gradient-to-br from-indigo-600 to-violet-700 p-6 text-white shadow-lg shadow-indigo-600/20">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold tracking-wider text-indigo-100 uppercase">
              Số dư khả dụng
            </span>
            <Wallet className="h-5 w-5 text-indigo-200" />
          </div>
          <div className="mt-3 text-3xl font-bold">
            {wallet ? formatCurrency(wallet.availableBalance, wallet.currency) : '—'}
          </div>
          <div className="mt-2 text-xs text-indigo-100">
            Trạng thái ví: <span className="font-semibold">{wallet?.status ?? '—'}</span>
          </div>
        </div>

        <div className="rounded-2xl border border-slate-200/80 bg-white p-6 shadow-2xs">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold tracking-wider text-slate-500 uppercase">
              Số dư chờ xử lý (Pending)
            </span>
            <Clock className="h-5 w-5 text-amber-500" />
          </div>
          <div className="mt-3 text-3xl font-bold text-slate-900">
            {wallet ? formatCurrency(wallet.pendingBalance, wallet.currency) : '—'}
          </div>
          <div className="mt-2 text-xs text-slate-500">
            Đơn vị tiền tệ: <span className="font-semibold">{wallet?.currency ?? 'VND'}</span>
          </div>
        </div>
      </div>

      <div className="overflow-hidden rounded-2xl border border-slate-200/80 bg-white shadow-2xs">
        <div className="border-b border-slate-100 px-6 py-4">
          <h2 className="text-base font-semibold text-slate-900">Lịch sử giao dịch</h2>
        </div>

        {loading ? (
          <div className="p-8 text-center text-sm text-slate-500">Đang tải giao dịch...</div>
        ) : transactions.length === 0 ? (
          <div className="p-10 text-center text-sm text-slate-500">Chưa có giao dịch nào.</div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="bg-slate-50 text-xs font-semibold text-slate-500 uppercase">
                <tr>
                  <th className="px-6 py-3">Loại giao dịch</th>
                  <th className="px-6 py-3">Mô tả</th>
                  <th className="px-6 py-3">Số tiền</th>
                  <th className="px-6 py-3">Số dư sau GD</th>
                  <th className="px-6 py-3">Thời gian</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {transactions.map((tx) => {
                  const isCredit = tx.direction === 'CREDIT';
                  return (
                    <tr key={tx.id} className="hover:bg-slate-50/70">
                      <td className="px-6 py-3.5">
                        <span className="inline-flex items-center gap-1.5 font-medium text-slate-800">
                          {isCredit ? (
                            <ArrowDownLeft className="h-4 w-4 text-emerald-600" />
                          ) : (
                            <ArrowUpRight className="h-4 w-4 text-rose-600" />
                          )}
                          {tx.type}
                        </span>
                      </td>
                      <td className="px-6 py-3.5 text-slate-600">{tx.description || tx.referenceId}</td>
                      <td
                        className={`px-6 py-3.5 font-semibold ${
                          isCredit ? 'text-emerald-600' : 'text-rose-600'
                        }`}
                      >
                        {isCredit ? '+' : '-'}
                        {formatCurrency(tx.amount, wallet?.currency)}
                      </td>
                      <td className="px-6 py-3.5 text-slate-700">
                        {formatCurrency(tx.balanceAfter, wallet?.currency)}
                      </td>
                      <td className="px-6 py-3.5 text-xs text-slate-500">
                        {formatDateTime(tx.createdAt)}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
};
