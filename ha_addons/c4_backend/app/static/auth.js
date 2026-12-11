(function (global) {
  'use strict';
  const tr = value => globalThis.C4I18n ? globalThis.C4I18n.t(value) : value;
  class C4Session {
    constructor(onLogout) { this.token = ''; this.account = null; this.generation = 0; this.controllers = new Set(); this.onLogout = onLogout; }
    remembered() { try { return localStorage.getItem('c4_vts:api_token') || ''; } catch (_) { return ''; } }
    async login(token) {
      this.clear(false); this.token = token; const generation = this.generation;
      try {
        const context = await this.request('session'); this.assert(generation);
        if (!context?.account || typeof context.account.id !== 'string' || !context.account.id) throw Error(tr('Compte de session non confirmé. Reconnectez-vous.'));
        this.account = {id:context.account.id, device_name:typeof context.account.device_name === 'string' ? context.account.device_name : tr('Compte courant')};
        try { localStorage.setItem('c4_vts:api_token', token); } catch (_) { /* Session remains usable without storage. */ }
      } catch (error) { if (generation === this.generation) { this.token = ''; this.account = null; try { localStorage.removeItem('c4_vts:api_token'); } catch (_) {} } throw error; }
    }
    assert(generation) { if (generation !== this.generation) throw new DOMException('Session terminée', 'AbortError'); }
    clear(notify = true, reason = '', preserveStorage = false) {
      this.generation++; this.token = ''; this.account = null;
      for (const controller of this.controllers) controller.abort(); this.controllers.clear();
      if (!preserveStorage) try { localStorage.removeItem('c4_vts:api_token'); } catch (_) { /* Storage may be disabled. */ }
      if (notify && this.onLogout) this.onLogout(reason);
    }
    async request(path, options = {}) {
      const generation = this.generation, controller = new AbortController(); this.controllers.add(controller);
      try {
        const { raw, conflictMessage, ...init } = options;
        const response = await fetch('api/v1/' + path, { ...init, headers: { Authorization: 'Bearer ' + this.token, ...(init.body ? { 'Content-Type': 'application/json' } : {}), ...init.headers }, signal: controller.signal, cache: 'no-store' });
        this.assert(generation);
        if (response.status === 401) { const message = tr('Session expirée. Sélectionnez à nouveau un compte.'); this.clear(true, message); throw Error(message); }
        if (!response.ok) {
          let detail; try { detail = (await response.json()).detail; } catch (_) { /* Non-JSON proxy error. */ }
          this.assert(generation);
          const displayDetail = global.C4I18n ? global.C4I18n.error(detail) : typeof detail === 'string' ? detail : detail ? JSON.stringify(detail) : '';
          const error = Error(response.status === 409 ? (conflictMessage || tr('Conflit de révision : votre brouillon est conservé. Exportez-le ou ouvrez la base enregistrée avant de réessayer.')) : displayDetail || 'Erreur ' + response.status + ' du backend');
          error.status = response.status; throw error;
        }
        const result = response.status === 204 ? null : raw ? await response.blob() : await response.json();
        this.assert(generation); return result;
      } finally { this.controllers.delete(controller); }
    }
  }
  global.C4Session = C4Session;
})(globalThis);
