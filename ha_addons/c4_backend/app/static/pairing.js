(function (global) {
  'use strict';
  class C4Accounts {
    constructor({token, update}) { this.token = token; this.update = update; this.epoch = 0; this.controllers = new Set(); }
    invalidate() { this.epoch++; for (const c of this.controllers) c.abort(); this.controllers.clear(); }
    async request(path, body) {
      const epoch = this.epoch, controller = new AbortController(); this.controllers.add(controller);
      const token = this.token();
      try {
        const response = await fetch('api/v1/access' + path, {method:body === undefined ? 'GET' : 'POST',
          headers:{...(token ? {Authorization:'Bearer ' + token} : {}), ...(body === undefined ? {} : {'Content-Type':'application/json'})},
          ...(body === undefined ? {} : {body:JSON.stringify(body)}), cache:'no-store', signal:controller.signal});
        if (epoch !== this.epoch || token !== this.token()) throw new DOMException('Session remplacée', 'AbortError');
        if (response.status === 401) return null;
        const data = await response.json();
        if (epoch !== this.epoch || token !== this.token()) throw new DOMException('Session remplacée', 'AbortError');
        if (!response.ok) throw Error(typeof data.detail === 'string' ? data.detail : 'Erreur d’appairage (' + response.status + ')');
        return data;
      } finally { this.controllers.delete(controller); }
    }
    async refresh() {
      const data = await this.request('');
      this.update(data ? {...data, available:true} : {accounts:[], requests:[], available:false});
    }
    async select(account_id) {
      const result = await this.request('/login', {account_id});
      if (!result?.token) throw Error('Ouvrez l’application depuis Home Assistant pour sélectionner un compte.');
      return result.token;
    }
    async decide(id, decision) {
      if (!['accept','reject'].includes(decision)) throw Error('Décision invalide');
      const result = await this.request('/requests/' + encodeURIComponent(id) + '/' + decision, {});
      if (!result) throw Error('Accès administrateur requis pour valider cette demande.');
      return result;
    }
  }
  global.C4Accounts = C4Accounts;
  global.C4PairingPanel = {props:['requests','accounts','busy','details','date'],emits:['decide','refresh'],template:'#pairing-panel-template'};
})(globalThis);
