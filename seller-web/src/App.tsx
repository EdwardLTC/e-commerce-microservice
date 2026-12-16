import { useCallback, useEffect, useState } from 'react';
import { Loader2 } from 'lucide-react';
import { api, getStoredTokens, setStoredTokens } from './api/client';
import { Layout, type NavRoute } from './components/Layout';
import { AuthPage } from './pages/AuthPage';
import { CreateProductWizard } from './pages/CreateProductWizard';
import { DashboardPage } from './pages/DashboardPage';
import { ProductDetailPage } from './pages/ProductDetailPage';
import { ProductsPage } from './pages/ProductsPage';
import { WalletPage } from './pages/WalletPage';
import type { UserProfile } from './types';

export function App() {
  const [user, setUser] = useState<UserProfile | null>(null);
  const [booting, setBooting] = useState(true);
  const [route, setRoute] = useState<NavRoute>({ name: 'dashboard' });

  const loadCurrentUser = useCallback(async () => {
    const tokens = getStoredTokens();
    if (!tokens?.access_token) {
      setUser(null);
      setBooting(false);
      return;
    }

    try {
      const me = await api.getMe();
      setUser(me);
    } catch {
      setStoredTokens(null);
      setUser(null);
    } finally {
      setBooting(false);
    }
  }, []);

  useEffect(() => {
    loadCurrentUser();
  }, [loadCurrentUser]);

  const handleLogout = async () => {
    await api.logout();
    setUser(null);
    setRoute({ name: 'dashboard' });
  };

  if (booting) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-slate-50">
        <Loader2 className="h-7 w-7 animate-spin text-indigo-600" />
      </div>
    );
  }

  if (!user) {
    return <AuthPage onSuccess={loadCurrentUser} />;
  }

  return (
    <Layout user={user} route={route} onNavigate={setRoute} onLogout={handleLogout}>
      {route.name === 'dashboard' && <DashboardPage onNavigate={setRoute} />}
      {route.name === 'products' && <ProductsPage onNavigate={setRoute} />}
      {route.name === 'create-product' && (
        <CreateProductWizard
          draftProductId={route.draftProductId}
          onNavigate={setRoute}
        />
      )}
      {route.name === 'product-detail' && (
        <ProductDetailPage productId={route.productId} onNavigate={setRoute} />
      )}
      {route.name === 'wallet' && <WalletPage />}
    </Layout>
  );
}

export default App;
