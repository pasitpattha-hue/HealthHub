import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { installMemoryStorage } from '../utils/__fixtures__/memoryStorage';
import {
  ensureFreshGoogleAccessToken,
  getStoredGoogleAuthState,
  HEALTHHUB_GOOGLE_AUTH_KEY,
  HEALTHHUB_GOOGLE_CLIENT_ID_KEY,
  signOutGoogleDrive,
} from './googleDriveAuth';

describe('HealthHub googleDriveAuth PKCE refresh', () => {
  beforeEach(() => {
    installMemoryStorage();
    localStorage.setItem(HEALTHHUB_GOOGLE_CLIENT_ID_KEY, 'test-client-id.apps.googleusercontent.com');
  });

  afterEach(() => {
    vi.restoreAllMocks();
    delete (window as { HealthHubDesktop?: unknown }).HealthHubDesktop;
  });

  it('returns existing valid access token without invoking IPC refresh', async () => {
    localStorage.setItem(
      HEALTHHUB_GOOGLE_AUTH_KEY,
      JSON.stringify({
        accessToken: 'fresh-token',
        expiresAt: Date.now() + 20 * 60_000,
        user: { email: 'user@example.com', name: 'Test User' },
      })
    );
    const refreshMock = vi.fn();
    (window as { HealthHubDesktop?: unknown }).HealthHubDesktop = {
      isElectron: true,
      refreshGoogleToken: refreshMock,
    };

    const token = await ensureFreshGoogleAccessToken();
    expect(token).toBe('fresh-token');
    expect(refreshMock).not.toHaveBeenCalled();
  });

  it('silently refreshes expired access token via HealthHubDesktop.refreshGoogleToken', async () => {
    localStorage.setItem(
      HEALTHHUB_GOOGLE_AUTH_KEY,
      JSON.stringify({
        accessToken: 'old-token',
        expiresAt: Date.now() - 10_000,
        user: { email: 'user@example.com', name: 'Test User' },
      })
    );
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response(JSON.stringify({ email: 'user@example.com', name: 'Test User' }), { status: 200 }))
    );
    const refreshMock = vi.fn(async () => ({
      ok: true,
      accessToken: 'renewed-token',
      expiresIn: 3600,
      hasRefreshToken: true,
    }));
    (window as { HealthHubDesktop?: unknown }).HealthHubDesktop = {
      isElectron: true,
      refreshGoogleToken: refreshMock,
    };

    const token = await ensureFreshGoogleAccessToken();
    expect(token).toBe('renewed-token');
    expect(refreshMock).toHaveBeenCalledTimes(1);
    expect(getStoredGoogleAuthState().accessToken).toBe('renewed-token');
    expect(getStoredGoogleAuthState().isSignedIn).toBe(true);
  });

  it('returns null cleanly when IPC refresh fails', async () => {
    localStorage.setItem(
      HEALTHHUB_GOOGLE_AUTH_KEY,
      JSON.stringify({
        accessToken: 'old-token',
        expiresAt: Date.now() - 10_000,
        user: null,
      })
    );
    (window as { HealthHubDesktop?: unknown }).HealthHubDesktop = {
      isElectron: true,
      refreshGoogleToken: vi.fn(async () => ({ ok: false, error: 'invalid_grant' })),
    };

    const token = await ensureFreshGoogleAccessToken();
    expect(token).toBeNull();
  });

  it('clears stored auth and calls clearGoogleTokens on sign out', async () => {
    localStorage.setItem(
      HEALTHHUB_GOOGLE_AUTH_KEY,
      JSON.stringify({
        accessToken: 'tok-123',
        expiresAt: Date.now() + 3_600_000,
        user: { email: 'user@example.com', name: 'User' },
      })
    );
    vi.stubGlobal('fetch', vi.fn(async () => new Response('', { status: 200 })));
    const clearMock = vi.fn(async () => true);
    (window as { HealthHubDesktop?: unknown }).HealthHubDesktop = {
      isElectron: true,
      clearGoogleTokens: clearMock,
    };

    const next = await signOutGoogleDrive();
    expect(clearMock).toHaveBeenCalledTimes(1);
    expect(next.isSignedIn).toBe(false);
    expect(next.accessToken).toBeNull();
  });
});
