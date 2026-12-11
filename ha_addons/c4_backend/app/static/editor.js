(function () {
  'use strict';
  const tr = value => globalThis.C4I18n ? globalThis.C4I18n.t(value) : value;
  const { createApp } = Vue;
  const clone = value => JSON.parse(JSON.stringify(value));
  const emptyFrames = () => ({ rows: [], markers: [], total: 0, marker_total: 0, has_more: false });
  const initial = () => ({
    accounts: [], pairingRequests: [], pairingOpen: false, accessAvailable: false, accessChecked: false, accessBusy: false,
    connected: false, currentAccount: null, tokenInput: '', busy: false, pendingTasks: 0, error: '', notice: '', tab: 'editor',
    projects: [], dumps: [], trips: [], project: null, draft: null, history: [],
    messageIndex: 0, signalIndex: 0, messageFilter: '', newOpen: false,
    newProject: { title: '', bus: '', source: '' }, dbcFile: null,
    manualUploadOpen: false, dump: null, dumpFile: null, dumpFormat: 'auto', dumpSource: 'unverified', rawConsent: false,
    channel: '', selectedStat: null, frames: emptyFrames(), frameOffset: 0,
    preview: null, previewOffset: 0, plotSignal: '', invalidFields: [],
    bindings: [], decoded: null, decoderError: '', decoderLoading: false, decoderSaving: false,
    listsSequence: 0, bindingSequence: 0, addressesRefresh:0,
    projectSequence: 0, dumpSequence: 0, frameSequence: 0, previewSequence: 0,
  });
  let vm, access, accessTimer;
  const session = new C4Session(reason => { access?.invalidate(); if (vm) { Object.assign(vm, initial()); vm.error = reason; } });
  const app = createApp({
    components: {PairingPanel: globalThis.C4PairingPanel || {}, FavoriteAddressesPanel: globalThis.C4FavoriteAddressesPanel || {}, McpPanel: globalThis.C4McpPanel || {}, McpResearchPanel:globalThis.C4McpResearchPanel||{}},
    data: () => ({ ...initial(), tabs: [{ id: 'editor', label: tr('Éditeur DBC') }, { id: 'dumps', label: tr('Dumps CAN') }, { id: 'trips', label: tr('Trajets') }, {id:'addresses',label:tr('Adresses favorites')}, {id:'mcp',label:tr('Assistant IA')}, {id:'research',label:tr('Propositions IA')}, {id:'pairing',label:tr('Appairage')}], confidences: [{ id: 'unknown', label: tr('Inconnue') }, { id: 'candidate', label: tr('Candidate') }, { id: 'corroborated', label: tr('Corroborée') }, { id: 'confirmed', label: tr('Confirmée') }] }),
    computed: {
      pendingPairings() { return this.pairingRequests.filter(r => r.status === 'pending'); },
      showPairingBanner() { return !!(this.accessAvailable && this.pendingPairings.length && !(this.connected ? this.tab === 'pairing' : this.pairingOpen)); },
      dirty() { return !!this.project && (JSON.stringify(this.draft) !== JSON.stringify(this.project.definition) || this.invalidFields.some(e => this.draft.messages.some(m => m.signals.includes(e.object)))); },
      message() { return this.draft?.messages[this.messageIndex] || null; },
      signal() { return this.message?.signals[this.signalIndex] || null; },
      filteredMessages() {
        const q = this.messageFilter.trim().toLowerCase();
        return (this.draft?.messages || []).map((m, i) => ({
          m, i, matchedSignal: q ? m.signals.findIndex(s => s.name.toLowerCase().includes(q)) : -1,
        })).filter(({ m, matchedSignal }) => !q || m.name.toLowerCase().includes(q) ||
          this.hex(m.frame_id).toLowerCase().includes(q) || String(m.frame_id).includes(q) || matchedSignal >= 0);
      },
      activeBinding() { return this.bindings.find(b => b.channel === this.channel) || null; },
      decoderProjects() {
        const logical = bus => ['confort', 'chargeur cd', 'ls.conf'].includes(String(bus).trim().toLowerCase()) ? 'LS.CONF' : bus;
        return this.projects.filter(p => logical(p.bus) === logical(this.channel));
      },
      channelStats() { return (this.dump?.stats || []).filter(s => s.bus === this.channel); },
      bitOwners() {
        const owners = Array.from({ length: 64 }, () => []);
        for (const [i, signal] of (this.message?.signals || []).entries()) {
          let bit = Number(signal.start);
          for (let n = 0; n < Math.min(64, Number(signal.length)); n++) {
            if (Number.isInteger(bit) && bit >= 0 && bit < 64) owners[bit].push(i);
            bit = signal.byte_order === 'little_endian' ? bit + 1 : bit % 8 === 0 ? bit + 15 : bit - 1;
          }
        }
        return owners;
      },
      plot() {
        const rows = this.preview?.rows || [], numeric = rows.filter(r => typeof r.values[this.plotSignal] === 'number' && Number.isFinite(r.values[this.plotSignal]));
        if (!numeric.length) return { points: [], min: '', max: '', axis: '' };
        const times = numeric.every(r => typeof r.time_ms === 'number' && Number.isFinite(r.time_ms));
        const x = r => times ? r.time_ms : r.index;
        const xs = numeric.map(x), ys = numeric.map(r => r.values[this.plotSignal]);
        const xmin = Math.min(...xs), xmax = Math.max(...xs), ymin = Math.min(...ys), ymax = Math.max(...ys);
        const points = [], segment = [];
        let previous = null;
        for (const r of rows) {
          const value = r.values[this.plotSignal];
          if (typeof value !== 'number' || !Number.isFinite(value)) { if (segment.length) points.push(segment.splice(0).join(' ')); previous = null; continue; }
          const sessionChanged = previous && (previous.session ?? null) !== (r.session ?? null);
          const timeDecreased = previous && Number.isFinite(previous.time_ms) && Number.isFinite(r.time_ms) && r.time_ms < previous.time_ms;
          if ((sessionChanged || timeDecreased) && segment.length) points.push(segment.splice(0).join(' '));
          segment.push((45 + ((x(r) - xmin) / (xmax - xmin || 1)) * 700).toFixed(2) + ',' + (150 - (value - ymin) / (ymax - ymin || 1) * 130).toFixed(2));
          previous = r;
        }
        if (segment.length) points.push(segment.join(' '));
        return { points, min: this.number(ymin, ''), max: this.number(ymax, ''), axis: (times ? tr('Temps (ms)') : tr('Index de trame')) + ' · ' + xmin + ' → ' + xmax };
      },
    },
    watch: {
      draft: { deep: true, handler() { this.preview = null; this.previewOffset = 0; this.previewSequence++; } },
    },
    methods: {
      async mcpRequest(path, options = {}) {
        const generation = session.generation, controller = new AbortController(); session.controllers.add(controller);
        try {
          const response = await fetch('api/v1/' + path, {...options, cache:'no-store', signal:controller.signal,
            headers:{...(session.token ? {Authorization:'Bearer '+session.token}:{}),
              ...(options.body ? {'Content-Type':'application/json'}:{}),...options.headers,'X-C4-MCP-Management':'1'}});
          session.assert(generation);
          const data = response.status === 204 ? null : await response.json(); session.assert(generation);
          if (!response.ok) {
            const error = Error([401,403].includes(response.status) ? tr('Ouvrez l’application depuis Home Assistant (Ingress) pour gérer les accès IA.') :
              data?.detail ? (globalThis.C4I18n?.error(data.detail) || String(data.detail)) : tr('Erreur de configuration (')+response.status+')');
            error.status = response.status; throw error;
          }
          return data;
        } finally { session.controllers.delete(controller); }
      },
      openPairing() { if (this.connected) this.tab = 'pairing'; else this.pairingOpen = true; },
      async refreshAccess() { if (access) await access.refresh(); },
      async selectAccount(id) {
        if (this.busy || this.accessBusy) return;
        this.accessBusy = true; this.error = '';
        try { this.tokenInput = await access.select(id); await this.login(); }
        catch (error) { if (error.name !== 'AbortError') this.error = error.message; }
        finally { this.accessBusy = false; }
      },
      async decidePairing(id, decision) {
        if (this.accessBusy) return;
        this.accessBusy = true; this.error = '';
        try { await access.decide(id, decision); await access.refresh(); }
        catch (error) { if (error.name !== 'AbortError') this.error = error.message; }
        finally { this.accessBusy = false; }
      },
      deviceDetails(device) { return [device.manufacturer, device.model, device.android_version && 'Android ' + device.android_version, device.app_version && tr('Appli ') + device.app_version].filter(Boolean).join(' · '); },
      pairingDate(value) { return value ? new Date(value).toLocaleString(globalThis.C4I18n?.state.locale || 'en') : ''; },
      dumpLabel(dump) { return dump?.origin ? tr('Capture ') + dump.origin.upload_id : dump?.filename || ''; },
      dumpDownloadName(dump) { return dump?.origin ? 'capture-' + dump.origin.upload_id + '.csv' : dump?.filename || 'capture.csv'; },
      sessionLabel(value) {
        const text = String(value ?? '—'), account = this.accounts.find(a => text.startsWith(a.device_id + '-'));
        return account ? text.slice(account.device_id.length + 1) : text.replace(/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}-(\d+)$/i, '$1');
      },
      async task(fn) {
        const generation = session.generation; this.pendingTasks++; this.busy = true; this.error = ''; this.notice = '';
        try { await fn(generation); }
        catch (error) { if (error.name !== 'AbortError' && generation === session.generation) this.error = error.message || String(error); }
        finally { if (generation === session.generation) { this.pendingTasks--; this.busy = this.pendingTasks > 0; } }
      },
      async login() {
        const token = this.tokenInput.trim(); if (!token || this.busy) return;
        this.busy = true; this.error = ''; this.tokenInput = ''; this.currentAccount = null; this.connected = false;
        const operation = session.login(token), generation = session.generation;
        try {
          await operation; session.assert(generation); this.currentAccount = session.account; this.connected = true; await this.reload();
        } catch (error) { if (generation === session.generation && error.name !== 'AbortError') { session.token = ''; session.account = null; this.currentAccount = null; this.connected = false; this.error = error.message || String(error); } }
        finally { if (generation === session.generation) this.busy = this.pendingTasks > 0; }
      },
      logout() { session.clear(); },
      async lists(generation) {
        const sequence = ++this.listsSequence;
        const result = await Promise.all([session.request('editor/dbcs'), session.request('editor/dumps'), session.request('trips'), session.request('editor/decoder')]);
        session.assert(generation);
        if (sequence === this.listsSequence) { [this.projects, this.dumps, this.trips] = result; this.bindings = result[3].bindings; return sequence; }
        return null;
      },
      addressRequest(path,options) { return session.request(path,options); },
      async reload() {
        if(this.tab==='addresses'){this.addressesRefresh++;return;}
        let selection;
        await this.task(async generation => {
          const accountId = this.selectionAccountId(), projectSequence = this.projectSequence;
          const listsSequence = await this.lists(generation); session.assert(generation);
          await this.refreshSelectedDump(generation); session.assert(generation);
          this.notice = this.dirty ? 'Données rechargées. Votre brouillon est conservé.' : 'Données rechargées.';
          const latest = this.projects.find(p => p.id === this.project?.id);
          if (latest && latest.revision !== this.project.revision) this.notice += ' Une nouvelle révision existe sur le serveur ; ouvrez la base pour la charger.';
          if (listsSequence !== null) selection = {generation, accountId, projectSequence, listsSequence};
        });
        // Background adoption must not call selectProject/task while reload (or
        // login) is busy. Manual selection stays available and wins this race.
        if (selection) await this.restoreProjectSelection(selection);
      },
      async refreshSelectedDump(generation) {
        if (!this.dump) return;
        const id = this.dump.id, sequence = ++this.dumpSequence;
        if (!this.dumps.some(d => d.id === id)) { this.clearDump(); return; }
        const dump = await session.request('editor/dumps/' + encodeURIComponent(id)); session.assert(generation);
        if (sequence !== this.dumpSequence || this.dump?.id !== id) return;
        const key = this.statKey(this.selectedStat);
        this.dump = dump;
        if (!dump.channels.includes(this.channel)) { this.channel = dump.channels[0] || ''; this.frameOffset = 0; }
        this.selectedStat = this.channelStats.find(s => this.statKey(s) === key) || null;
        if (key && !this.selectedStat) this.frameOffset = 0;
        this.preview = null; this.previewSequence++;
        await this.loadFrames();
      },
      allowDiscard() { return !this.dirty || window.confirm(tr('Le brouillon contient des modifications non enregistrées. Les abandonner ?')); },
      dbcSelectionKey(accountId) {
        return typeof accountId === 'string' && accountId.length > 0 && accountId.length <= 128 ? 'canorama:dbc-selection:' + accountId : null;
      },
      selectionAccountId() {
        const id = this.currentAccount?.id;
        return this.connected && id && session.account?.id === id ? id : null;
      },
      forgetProjectSelection(accountId, expectedId) {
        const key = this.dbcSelectionKey(accountId); if (!key) return;
        try { if (expectedId === undefined || localStorage.getItem(key) === expectedId) localStorage.removeItem(key); }
        catch (_) { /* Optional preference storage must not block editing. */ }
      },
      rememberedProjectSelection(accountId) {
        const key = this.dbcSelectionKey(accountId); if (!key) return null;
        try {
          const id = localStorage.getItem(key);
          if (typeof id === 'string' && /^[a-f0-9]{32}$/.test(id)) return id;
          if (id !== null && id !== undefined) this.forgetProjectSelection(accountId, id);
        } catch (_) { /* Disabled/denied localStorage means no automatic restore. */ }
        return null;
      },
      rememberProjectSelection(id) {
        const key = this.dbcSelectionKey(this.selectionAccountId());
        if (!key || typeof id !== 'string' || !/^[a-f0-9]{32}$/.test(id)) return;
        try { localStorage.setItem(key, id); } catch (_) { /* Keep the adopted project usable. */ }
      },
      projectRestoreCurrent(selection) {
        return selection.generation === session.generation && selection.accountId !== null &&
          selection.accountId === this.selectionAccountId() && selection.projectSequence === this.projectSequence &&
          selection.listsSequence === this.listsSequence && !this.project && !this.draft && !this.newOpen;
      },
      async loadProject(id, generation, current) {
        const project = await session.request('editor/dbcs/' + encodeURIComponent(id)); session.assert(generation);
        if (!current()) return;
        if (project?.id !== id) throw Error(tr('La base reçue ne correspond pas à la sélection.'));
        this.adopt(project);
      },
      async restoreProjectSelection(selection) {
        if (!this.projectRestoreCurrent(selection)) return;
        const id = this.rememberedProjectSelection(selection.accountId); if (!id) return;
        if (!this.projects.some(project => project.id === id)) {
          this.forgetProjectSelection(selection.accountId, id); return;
        }
        const current = () => this.projectRestoreCurrent(selection) &&
          this.rememberedProjectSelection(selection.accountId) === id && this.projects.some(project => project.id === id);
        try { await this.loadProject(id, selection.generation, current); }
        catch (error) {
          if (error.name === 'AbortError' || !current()) return;
          if (error.status === 404 || error.status === 410) this.forgetProjectSelection(selection.accountId, id);
          else this.error = error.message || String(error); // Retry the same ID on the next reload.
        }
      },
      adopt(project) {
        this.projectSequence++;
        this.project = project; this.draft = clone(project.definition); this.messageIndex = 0; this.signalIndex = 0;
        this.messageFilter = '';
        this.history = []; this.invalidFields = []; this.preview = null; this.previewOffset = 0;
        this.rememberProjectSelection(project.id);
      },
      chooseMessage(index) {
        const item = this.filteredMessages.find(item => item.i === index);
        if (!item) return;
        this.messageIndex = index; this.signalIndex = Math.max(0, item.matchedSignal);
      },
      revealMessage() {
        this.messageFilter = '';
        this.$nextTick(() => this.$refs.messageList?.querySelector('[aria-pressed="true"]')?.scrollIntoView({ block: 'nearest' }));
      },
      async selectProject(id) {
        if (this.busy) return;
        if (!this.allowDiscard()) return;
        const sequence = ++this.projectSequence;
        const accountId = this.selectionAccountId();
        if (!id) { this.project = null; this.draft = null; this.preview = null; this.previewOffset = 0; this.forgetProjectSelection(accountId); return; }
        await this.task(async generation => {
          await this.loadProject(id, generation, () => sequence === this.projectSequence && accountId === this.selectionAccountId());
        });
      },
      async createProject() {
        if (!this.allowDiscard()) return;
        this.projectSequence++;
        const fields = clone(this.newProject), file = this.dbcFile;
        await this.task(async generation => {
          if (!fields.title.trim() || !fields.bus.trim()) throw Error(tr('Titre et réseau requis.'));
          if (file) {
            if (file.size > 1048576) throw Error(tr('Le DBC dépasse 1 Mio.'));
            fields.dbc_text = await file.text(); session.assert(generation);
          }
          const project = await session.request('editor/dbcs', { method: 'POST', body: JSON.stringify(fields) }); session.assert(generation);
          this.adopt(project); this.newOpen = false; this.dbcFile = null; this.newProject = { title: '', bus: '', source: '' };
          await this.lists(generation); session.assert(generation); this.notice = tr('Base créée.');
        });
      },
      validate() {
        const relevant = this.invalidFields.filter(e => (this.draft?.messages || []).some(m => m.signals.includes(e.object)));
        if (relevant.length) throw Error(relevant.map(e => e.error).join(' · '));
        const names = new Set(), ids = new Set(), identifier = /^[A-Za-z_][A-Za-z0-9_]*$/;
        if (!this.draft.title.trim() || !this.draft.bus.trim()) throw Error(tr('Titre et réseau requis.'));
        for (const m of this.draft.messages) {
          if (!identifier.test(m.name) || names.has(m.name)) throw Error(tr('Nom de message invalide ou dupliqué : ') + m.name);
          names.add(m.name);
          const key = m.frame_id + ':' + m.extended;
          if (ids.has(key)) throw Error(tr('Identifiant CAN dupliqué : ') + key); ids.add(key);
          if (!Number.isInteger(m.frame_id) || m.frame_id < 0 || m.frame_id > (m.extended ? 0x1fffffff : 0x7ff)) throw Error(tr('Identifiant CAN invalide : ') + m.name);
          if (!Number.isInteger(m.length) || m.length < 0 || m.length > 8) throw Error(tr('DLC attendu de 0 à 8 : ') + m.name);
          const signals = new Set();
          for (const s of m.signals) {
            if (!identifier.test(s.name) || signals.has(s.name)) throw Error(tr('Nom de signal invalide ou dupliqué : ') + s.name); signals.add(s.name);
            if (!Number.isInteger(s.start) || s.start < 0 || s.start > 63 || !Number.isInteger(s.length) || s.length < 1 || s.length > 64) throw Error(tr('Géométrie invalide : ') + s.name);
            for (const field of ['scale', 'offset']) if (typeof s[field] !== 'number' || !Number.isFinite(s[field])) throw Error(tr('Nombre invalide : ') + s.name + ' / ' + field);
            for (const field of ['minimum', 'maximum']) if (s[field] !== null && (typeof s[field] !== 'number' || !Number.isFinite(s[field]))) throw Error(tr('Borne invalide : ') + s.name);
          }
        }
      },
      async save() {
        if (!this.project) return;
        await this.task(async generation => {
          this.validate(); const id = this.project.id, snapshot = JSON.stringify(this.draft);
          const project = await session.request('editor/dbcs/' + id, { method: 'PUT', body: JSON.stringify({ base_revision: this.project.revision, definition: JSON.parse(snapshot) }) }); session.assert(generation);
          if (this.project?.id === id) { this.project = project; if (JSON.stringify(this.draft) === snapshot) this.draft = clone(project.definition); this.history = []; this.preview = null; this.previewOffset = 0; }
          await this.lists(generation); session.assert(generation); await this.loadFrames(); session.assert(generation); this.notice = 'Révision ' + project.revision + ' enregistrée.';
        });
      },
      async loadHistory(event) {
        if (!this.project || (event && !event.target.open)) return;
        const id = this.project.id;
        await this.task(async generation => { const history = await session.request('editor/dbcs/' + id + '/history'); session.assert(generation); if (this.project?.id === id) this.history = history; });
      },
      async restore(revision) {
        if (!this.project || !this.allowDiscard() || !window.confirm(tr('Restaurer la révision ') + revision + tr(' dans une nouvelle révision ?'))) return;
        await this.task(async generation => {
          const id = this.project.id;
          const project = await session.request('editor/dbcs/' + id + '/restore', { method: 'POST', body: JSON.stringify({ base_revision: this.project.revision, revision }) }); session.assert(generation);
          if (this.project?.id === id) this.adopt(project);
          await this.lists(generation); session.assert(generation); this.notice = 'Révision ' + revision + ' restaurée dans la révision ' + project.revision + '.';
        });
      },
      addMessage() {
        if (!this.draft) return;
        let n = 1; while (this.draft.messages.some(m => m.name === 'Message_' + n)) n++;
        let id = 0; while (this.draft.messages.some(m => !m.extended && m.frame_id === id)) id++;
        this.draft.messages.push({ name: 'Message_' + n, original_name: null, frame_id: id, extended: false, length: 8, cycle_time: null, comment: '', signals: [] });
        this.messageIndex = this.draft.messages.length - 1; this.signalIndex = 0;
        this.revealMessage();
      },
      removeMessage() { if (window.confirm(tr('Supprimer ce message et ses signaux du brouillon ?'))) { this.draft.messages.splice(this.messageIndex, 1); this.messageIndex = 0; this.signalIndex = 0; } },
      addSignal() {
        if (!this.message) return;
        let n = 1; while (this.message.signals.some(s => s.name === 'Signal_' + n)) n++;
        this.message.signals.push({ name: 'Signal_' + n, original_name: null, start: 0, length: 8, byte_order: 'little_endian', is_signed: false, scale: 1, offset: 0, minimum: null, maximum: null, unit: '', comment: '', choices: {}, is_float: false, is_multiplexer: false, multiplexer_signal: null, multiplexer_ids: null, confidence: 'unknown', source: '' });
        this.signalIndex = this.message.signals.length - 1;
      },
      setFieldError(field, error) {
        this.invalidFields = this.invalidFields.filter(e => e.object !== this.signal || e.field !== field);
        if (error) { this.invalidFields.push({ object: this.signal, field, error }); this.error = error; } else this.error = '';
      },
      setMuxIds(value) {
        const entries = value.trim() ? value.split(',').map(s => s.trim()) : [];
        if (entries.length > 1024 || entries.some(v => !/^\d+$/.test(v) || !Number.isSafeInteger(Number(v)))) { this.setFieldError('mux', tr('Valeurs du sélecteur : entiers positifs séparés par des virgules (1 024 maximum).')); return; }
        this.signal.multiplexer_ids = entries.length ? [...new Set(entries.map(Number))] : null; this.setFieldError('mux', '');
      },
      setChoices(value) {
        try {
          const choices = JSON.parse(value || '{}');
          if (!choices || Array.isArray(choices) || typeof choices !== 'object' || Object.entries(choices).some(([k, v]) => !/^-?\d+$/.test(k) || typeof v !== 'string')) throw Error();
          this.signal.choices = choices; this.setFieldError('choices', '');
        } catch (_) { this.setFieldError('choices', tr('Énumérations : objet JSON attendu, clés entières et libellés texte.')); }
      },
      async importDump() {
        if (!this.rawConsent) return;
        const file = this.dumpFile, format = this.dumpFormat, source = this.dumpSource;
        await this.task(async generation => {
          if (!file) throw Error(tr('Choisissez un fichier.')); if (file.size > 8 * 1048576) throw Error(tr('Le dump dépasse 8 Mio.'));
          const content = await file.text(); session.assert(generation);
          const dump = await session.request('editor/dumps/import', { method: 'POST', body: JSON.stringify({ filename: file.name, format, source, content, raw_consent: true }) }); session.assert(generation);
          this.adoptDump(dump); this.rawConsent = false; await this.lists(generation); session.assert(generation);
          this.notice = 'Dump importé : ' + dump.frame_count + ' trames.'; await this.loadFrames();
        });
      },
      openTab(tab) { if (tab === 'dumps') this.backToDumps(); this.tab = tab; },
      backToDumps() {
        this.dumpSequence++; this.bindingSequence++; this.decoderSaving = false;
        this.clearDump(); window.scrollTo(0, 0);
      },
      clearDump() {
        this.dump = null; this.channel = ''; this.selectedStat = null; this.frameOffset = 0;
        this.frames = emptyFrames(); this.decoded = null; this.decoderError = ''; this.decoderLoading = false;
        this.preview = null; this.previewOffset = 0; this.frameSequence++; this.previewSequence++;
      },
      adoptDump(dump) { this.clearDump(); this.dump = dump; this.channel = dump.channels[0] || ''; },
      async selectDump(id) {
        const sequence = ++this.dumpSequence;
        this.clearDump();
        if (!id) return;
        await this.task(async generation => { const dump = await session.request('editor/dumps/' + encodeURIComponent(id)); session.assert(generation); if (sequence === this.dumpSequence) { this.adoptDump(dump); window.scrollTo(0, 0); await this.loadFrames(); } });
      },
      channelChanged() { this.selectedStat = null; this.frameOffset = 0; this.preview = null; this.previewOffset = 0; this.previewSequence++; this.loadFrames(); },
      statKey(stat) { return stat ? stat.can_id + ':' + stat.extended : ''; },
      chooseStat(key) { this.selectedStat = this.channelStats.find(s => this.statKey(s) === key) || null; this.frameOffset = 0; this.preview = null; this.previewOffset = 0; this.previewSequence++; this.loadFrames(); },
      async setDecoder(projectId) {
        if (!this.dump || !projectId || this.decoderSaving) return;
        const channel = this.channel, sequence = ++this.bindingSequence, frameSequence = ++this.frameSequence;
        this.decoderSaving = true; this.decoded = null; this.decoderError = '';
        await this.task(async generation => {
          try {
            const binding = await session.request('editor/decoder', { method: 'PUT', body: JSON.stringify({ channel, project_id: projectId }) }); session.assert(generation);
            if (sequence !== this.bindingSequence) return;
            this.bindings = this.bindings.filter(b => b.channel !== channel).concat(binding);
            if (this.channel === channel && this.dump) await this.loadFrames();
          } finally { if (generation === session.generation && sequence === this.bindingSequence) { this.decoderSaving = false; if (frameSequence === this.frameSequence) this.decoderLoading = false; } }
        });
      },
      async loadFrames() {
        if (!this.dump) return;
        const sequence = ++this.frameSequence, id = this.dump.id;
        const body = { channel: this.channel, limit: 200, offset: this.frameOffset };
        if (this.selectedStat) { body.frame_id = this.selectedStat.can_id; body.extended = this.selectedStat.extended; }
        const query = new URLSearchParams(body);
        this.frames = emptyFrames(); this.decoded = null; this.decoderError = ''; this.decoderLoading = true;
        await this.task(async generation => {
          const results = await Promise.allSettled([
            session.request('editor/dumps/' + encodeURIComponent(id) + '/frames?' + query),
            session.request('editor/dumps/' + encodeURIComponent(id) + '/decode', { method: 'POST', body: JSON.stringify(body) }),
          ]);
          session.assert(generation);
          if (sequence !== this.frameSequence || this.dump?.id !== id) return;
          this.decoderLoading = false;
          if (results[0].status === 'fulfilled') this.frames = results[0].value;
          else if (results[0].reason.name !== 'AbortError') this.error = results[0].reason.message;
          if (results[1].status === 'fulfilled') this.decoded = results[1].value;
          else if (results[1].reason.name !== 'AbortError') this.decoderError = results[1].reason.message;
        });
      },
      async linkDump() {
        if (!this.project || !this.dump || this.dirty) return;
        const id = this.dump.id;
        const body = { project_id: this.project.id, revision: this.project.revision, channel: this.channel };
        await this.task(async generation => {
          await session.request('editor/dumps/' + id + '/link', { method: 'POST', body: JSON.stringify(body) }); session.assert(generation);
          const dump = await session.request('editor/dumps/' + id); session.assert(generation); if (this.dump?.id === id) this.dump = dump;
          await this.lists(generation); session.assert(generation); this.notice = 'Canal associé à la révision ' + body.revision + '.';
        });
      },
      async deleteDump() {
        if (!this.dump || !window.confirm(tr('Supprimer définitivement ce dump, ses payloads et ses associations ?'))) return;
        const id = this.dump.id;
        await this.task(async generation => {
          await session.request('editor/dumps/' + id, { method: 'DELETE' }); session.assert(generation);
          if (this.dump?.id === id) { this.dumpSequence++; this.clearDump(); }
          await this.lists(generation); session.assert(generation); this.notice = tr('Dump supprimé.');
        });
      },
      async runPreview() {
        if (!this.project || !this.dump || !this.selectedStat) return;
        const sequence = ++this.previewSequence;
        await this.task(async generation => {
          this.validate();
          const body = { project_id: this.project.id, base_revision: this.project.revision, definition: clone(this.draft), dump_id: this.dump.id, channel: this.channel, frame_id: this.selectedStat.can_id, extended: this.selectedStat.extended, limit: 2000, offset: this.previewOffset };
          const preview = await session.request('editor/preview', { method: 'POST', body: JSON.stringify(body) }); session.assert(generation);
          if (sequence === this.previewSequence) { this.preview = preview; if (!preview.signal_names.includes(this.plotSignal)) this.plotSignal = preview.signal_names[0] || ''; }
        });
      },
      blobDownload(blob, filename) {
        const url = URL.createObjectURL(blob), a = document.createElement('a'); a.href = url; a.download = filename; a.click(); setTimeout(() => URL.revokeObjectURL(url), 1000);
      },
      exportDraft() { this.blobDownload(new Blob([JSON.stringify({ base_revision: this.project.revision, definition: this.draft }, null, 2)], { type: 'application/json' }), 'brouillon-dbc.json'); },
      async download(path, filename) { await this.task(async generation => { const blob = await session.request(path, { raw: true }); session.assert(generation); this.blobDownload(blob, filename); }); },
      bitConflict(bit) {
        const signals = this.bitOwners[bit].map(i => this.message.signals[i]);
        return signals.some((a, i) => signals.slice(i + 1).some(b => {
          // Disjoint branches of the same selector never occupy a bit together.
          const sameSelector = a.multiplexer_signal && a.multiplexer_signal === b.multiplexer_signal;
          if (sameSelector && a.multiplexer_ids?.length && b.multiplexer_ids?.length) {
            return a.multiplexer_ids.some(id => b.multiplexer_ids.includes(id));
          }
          return true;
        }));
      },
      bitClass(bit) { const owners = this.bitOwners[bit]; return { used: owners.length, chosen: owners.includes(this.signalIndex), overlap: this.bitConflict(bit), outside: bit >= this.message.length * 8 }; },
      bitTitle(bit) { return 'Bit ' + bit + ' : ' + (this.bitOwners[bit].map(i => this.message.signals[i].name).join(', ') || tr('libre')); },
      nullable(value) { return value === '' ? null : Number(value); },
      hex(value) { return '0x' + Number(value).toString(16).toUpperCase(); },
      spaced(value) { return (value.match(/.{1,2}/g) || []).join(' '); },
      date(value) { return value ? new Date(value).toLocaleString(globalThis.C4I18n?.state.locale || 'en') : '—'; },
      number(value, unit) { return value == null ? tr('Indisponible') : Number(value).toLocaleString(globalThis.C4I18n?.state.locale || 'en', { maximumFractionDigits: 3 }) + (unit ? ' ' + unit : ''); },
      projectName(id) { return this.projects.find(p => p.id === id)?.title || id; },
    },
    mounted() {
      access = new C4Accounts({token:() => session.token, update:data => {
        this.accounts = data.accounts; this.pairingRequests = data.requests; this.accessAvailable = data.available; this.accessChecked = true;
      }});
      const poll = async () => {
        try { if (!this.accessBusy && (!this.accessChecked || this.accessAvailable || session.token)) await access.refresh(); }
        catch (error) { if (error.name !== 'AbortError') this.error = tr('Appairage : ') + error.message; }
        accessTimer = setTimeout(poll, 3000);
      };
      poll();
      const remembered = session.remembered(); if (remembered) { this.tokenInput = remembered; this.login(); }
    },
    beforeUnmount() { clearTimeout(accessTimer); access?.invalidate(); },
  });
  if (globalThis.C4I18n && app.mixin) app.mixin(globalThis.C4I18n.mixin);
  vm = app.mount('#app');
})();
