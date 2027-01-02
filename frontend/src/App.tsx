import { BrowserRouter, Navigate, Route, Routes } from "react-router";
import { BASE_PATH } from "./api/client";
import { AuthProvider, useAuth } from "./auth";
import { RequireAuth } from "./components/Guards";
import { Layout } from "./components/Layout";
import { AccountPage } from "./pages/AccountPage";
import { AuditPage } from "./pages/admin/AuditPage";
import { ReportsPage } from "./pages/admin/ReportsPage";
import { VenueReportPage } from "./pages/VenueReportPage";
import { UsersPage } from "./pages/admin/UsersPage";
import { VenuesPage } from "./pages/admin/VenuesPage";
import { HomePage } from "./pages/HomePage";
import { LoginPage } from "./pages/LoginPage";
import { NotificationsPage } from "./pages/NotificationsPage";
import { RegisterPage } from "./pages/RegisterPage";
import { ConfirmRegistrationPage } from "./pages/ConfirmRegistrationPage";
import { ForgotPasswordPage } from "./pages/ForgotPasswordPage";
import { ResetPasswordPage } from "./pages/ResetPasswordPage";
import { VenuePeoplePage } from "./pages/VenuePeoplePage";
import { VenueSettingsPage } from "./pages/VenueSettingsPage";
import { MyReviewsPage } from "./pages/review/MyReviewsPage";
import { ReviewPage } from "./pages/review/ReviewPage";
import { MySubmissionsPage } from "./pages/submission/MySubmissionsPage";
import { NewSubmissionPage } from "./pages/submission/NewSubmissionPage";
import { SubmissionPage } from "./pages/submission/SubmissionPage";
import { SubmitPage } from "./pages/submission/SubmitPage";
import { VenueSubmissionsPage } from "./pages/submission/VenueSubmissionsPage";

export function App() {
  return (
    <AuthProvider>
      <BrowserRouter basename={BASE_PATH || undefined}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/login" element={<LoginPage />} />
            <Route path="/register" element={<RegisterPage />} />
            <Route path="/confirm-registration" element={<ConfirmRegistrationPage />} />
            <Route path="/forgot-password" element={<ForgotPasswordPage />} />
            <Route path="/reset-password" element={<ResetPasswordPage />} />
            <Route path="/" element={<RequireAuth><HomePage /></RequireAuth>} />
            <Route path="/account" element={<RequireAuth><AccountPage /></RequireAuth>} />
            <Route path="/venues/:venueId/people" element={<RequireAuth><VenuePeoplePage /></RequireAuth>} />
            <Route path="/venues/:venueId/settings" element={<RequireAuth><VenueSettingsPage /></RequireAuth>} />
            <Route path="/venues/:venueId/submissions" element={<RequireAuth><VenueSubmissionsPage /></RequireAuth>} />
            <Route path="/venues/:venueId/submit" element={<RequireAuth><NewSubmissionPage /></RequireAuth>} />
            <Route path="/notifications" element={<RequireAuth><Inbox /></RequireAuth>} />
            <Route path="/reviews" element={<RequireAuth><MyReviewsPage /></RequireAuth>} />
            <Route path="/reviews/:assignmentId" element={<RequireAuth><ReviewPage /></RequireAuth>} />
            <Route path="/submit" element={<RequireAuth><SubmitPage /></RequireAuth>} />
            <Route path="/submissions" element={<RequireAuth><MySubmissionsPage /></RequireAuth>} />
            <Route path="/submissions/:submissionId" element={<RequireAuth><SubmissionPage /></RequireAuth>} />
            <Route path="/admin/venues" element={<RequireAuth admin><VenuesPage /></RequireAuth>} />
            <Route path="/admin/users" element={<RequireAuth admin><UsersPage /></RequireAuth>} />
            <Route path="/admin/reports" element={<RequireAuth admin><ReportsPage /></RequireAuth>} />
            <Route path="/venues/:venueId/report" element={<RequireAuth><VenueReportPage /></RequireAuth>} />
            <Route path="/admin/audit" element={<RequireAuth admin><AuditPage /></RequireAuth>} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  );
}

function Inbox() {
  const { refreshUnread } = useAuth();
  return <NotificationsPage onChange={() => void refreshUnread()} />;
}
