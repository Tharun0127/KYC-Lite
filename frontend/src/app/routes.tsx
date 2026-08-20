import { Suspense, lazy } from 'react';
import { Navigate, Route, Routes } from 'react-router-dom';
import { AppLayout } from './AppLayout';
import { RequireAuth } from '@features/auth/RequireAuth';
import { Loading } from '@components/Feedback';

/**
 * Route-level code splitting.
 *
 * Each screen is its own chunk, so a checker who only ever opens the queue and a case
 * never downloads the four-step wizard. The login screen is eager because it is the
 * first thing an unauthenticated visitor needs.
 */
const LoginPage = lazy(() => import('@features/auth/LoginPage'));
const ApplicationsListPage = lazy(() => import('@features/applications/ApplicationsListPage'));
const ApplicationWizardPage = lazy(() => import('@features/applications/ApplicationWizardPage'));
const ApplicationDetailPage = lazy(() => import('@features/applications/ApplicationDetailPage'));
const AuditTimelinePage = lazy(() => import('@features/applications/AuditTimelinePage'));

export function AppRoutes() {
  return (
    <Suspense fallback={<Loading label="Loading screen" />}>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route
          element={
            <RequireAuth>
              <AppLayout />
            </RequireAuth>
          }
        >
          <Route path="/applications" element={<ApplicationsListPage />} />
          <Route path="/applications/new" element={<ApplicationWizardPage />} />
          <Route path="/applications/:id" element={<ApplicationDetailPage />} />
          <Route path="/applications/:id/audit" element={<AuditTimelinePage />} />
        </Route>
        <Route path="/" element={<Navigate to="/applications" replace />} />
        <Route path="*" element={<Navigate to="/applications" replace />} />
      </Routes>
    </Suspense>
  );
}
