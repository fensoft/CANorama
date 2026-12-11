(function(global){
  'use strict';
  const tr = value => globalThis.C4I18n ? globalThis.C4I18n.t(value) : value;
  const MAX_FILE=32*1024*1024;
  const blankSettings=()=>({enabled:false,account_ids:[],public_url:''});
  const WINDOWS_TOKEN_SETUP="$env:CANORAMA_MCP_TOKEN = Read-Host 'Collez la clé CANorama'\n[Environment]::SetEnvironmentVariable('CANORAMA_MCP_TOKEN',$env:CANORAMA_MCP_TOKEN,'User')";
  const manualKeyGuide=`<p>{{ tr("Cette clé authentifie Codex auprès de CANorama : ce n’est pas une clé API OpenAI." ) }}</p>
    <ol>
      <li>{{ tr("Sur le PC Windows où fonctionne Codex, ouvrez PowerShell." ) }}</li>
      <li>{{ tr("Exécutez ces deux lignes. Collez la clé uniquement lorsque PowerShell vous la demande : elle n’est pas inscrite dans les commandes ni leur historique. Ne collez jamais la clé dans une conversation." ) }}
        <textarea :value="windowsTokenSetup" readonly rows="3" :aria-label="tr('Commandes PowerShell sans clé intégrée')" @focus="$event.target.select()"></textarea>
      </li>
      <li>{{ tr("Dans la configuration MCP de Codex, ajoutez ce bloc, ou remplacez l’entrée CANorama existante. Il contient l’adresse et le nom de la variable, jamais la clé." ) }}
        <textarea v-if="endpoint" :value="tokenConfig" readonly rows="4" :aria-label="tr('Configuration Codex avec référence à la clé locale')" @focus="$event.target.select()"></textarea>
        <p v-else>{{ tr("Enregistrez les réglages réseau ci-dessus pour obtenir ce bloc." ) }}</p>
      </li>
      <li>{{ tr("Redémarrez complètement Codex et toutes les fenêtres VS Code sur ce PC pour charger la nouvelle variable." ) }}</li>
      <li>{{ tr("Dans Codex, demandez : « Liste mes bases DBC CANorama » pour vérifier la connexion." ) }}</li>
    </ol>`;
  global.C4McpPanel={
    props:['request','accounts','projects','currentAccount'],
    data:()=>({form:blankSettings(),savedSettings:{},configuredHaUrl:'',serverAccounts:[],tokens:[],clients:[],pending:[],
      section:'oauth',initialized:false,alive:true,busy:false,backgroundRequests:0,denied:false,sequence:0,fileSequence:0,error:'',notice:'',
      editTokenId:'',editAccountIds:[],tokenLabel:'',newToken:'',tokenExpires:null,documentText:'',fileName:'',fileLoading:false,
      backupName:'',projectId:'',pageId:'',previewWidth:960,previewUrl:'',previewWarnings:[],previewErrors:[],
      connectionResult:'',poll:null}),
    computed:{
      accountChoices(){return this.initialized?this.serverAccounts:(this.accounts||[]);},
      currentAccountId(){return typeof this.currentAccount==='string'?this.currentAccount:this.currentAccount?.id||'';},
      effectiveAccountId(){return this.currentAccountId;},
      selectedAccountIds(){return [...new Set(this.form.account_ids||[])];},
      selectedAccountNames(){return this.accountNames(this.selectedAccountIds);},
      currentAccountName(){return this.currentAccount?.device_name||this.accountLabel(this.currentAccountId)||tr('Compte courant');},
      selectedProject(){return (this.projects||[]).find(p=>p.id===this.projectId)||null;},
      endpoint(){return this.savedSettings.mcp_url||'';},
      codexConfig(){return this.endpoint?'[mcp_servers.canorama]\nurl = '+JSON.stringify(this.endpoint):'';},
      tokenConfig(){return this.endpoint?'[mcp_servers.canorama]\nurl = '+JSON.stringify(this.endpoint)+'\nbearer_token_env_var = "CANORAMA_MCP_TOKEN"':'';},
      windowsTokenSetup(){return WINDOWS_TOKEN_SETUP.replace('Collez la clé CANorama', tr('Paste the CANorama key'));},
      canImport(){return !!(this.documentText&&this.effectiveAccountId&&this.backupName.trim());}
    },
    mounted(){this.configuredHaUrl=this.readHaPublicUrl();if(this.currentAccountId)this.form.account_ids=[this.currentAccountId];this.reload();this.poll=setInterval(()=>this.backgroundRequests?false:this.reload(true,true),5000);},
    beforeUnmount(){this.alive=false;this.sequence++;this.fileSequence++;if(this.poll)clearInterval(this.poll);this.clearToken();this.clearPreview();this.documentText='';},
    watch:{currentAccount(){this.sequence++;this.busy=false;this.clearToken();this.cancelEditAccounts();this.error='';this.notice='';}},
    methods:{
      selectSection(section,event){
        if(!['oauth','advanced'].includes(section))return;
        if(section!=='advanced')this.clearToken();
        this.section=section;
        if(event)event.currentTarget.parentElement.querySelector('#mcp-'+section+'-tab')?.focus();
      },
      readHaPublicUrl(){
        try{
          const value=global.parent?.document?.querySelector('home-assistant')?.hass?.config?.external_url;
          if(typeof value!=='string'||!value.trim())return '';
          const url=new global.URL(value.trim());
          return url.protocol==='https:'&&!url.username&&!url.password&&url.pathname==='/'&&!url.search&&!url.hash?url.origin:'';
        }catch(_){return '';}
      },
      async api(path,method,body){
        return this.request(path,{...(method?{method}:{}),headers:{'X-C4-MCP-Management':'1'},...(body===undefined?{}:{body:JSON.stringify(body)})});
      },
      async run(work,apply,silent=false,background=false){
        if(this.busy||!this.alive)return false;
        const seq=++this.sequence,account=this.currentAccountId;
        if(background)this.backgroundRequests++;else this.busy=true;
        if(!silent){this.error='';this.notice='';}
        try{const result=await work();if(!this.alive||seq!==this.sequence||account!==this.currentAccountId)return false;apply(result);return true;}
        catch(error){if(this.alive&&seq===this.sequence&&account===this.currentAccountId&&error.name!=='AbortError'){
          const denied=error.status===403||/\b403\b|forbidden|ingress|administrateur/iu.test(error.message||'');
          if(denied){this.denied=true;this.clearToken();this.error=tr('Ouvrez cet atelier depuis Home Assistant avec les droits de gestion pour accéder à ces réglages.');}
          else if(!silent)this.error=error.message||tr('Action impossible pour le moment.');
        }return false;}
        finally{
          if(background)this.backgroundRequests=Math.max(0,this.backgroundRequests-1);
          else if(this.alive&&seq===this.sequence)this.busy=false;
        }
      },
      applyState(data,listsOnly=false){
        if(!data||!data.settings||!Array.isArray(data.tokens)||!Array.isArray(data.pending)||!Array.isArray(data.clients)||!Array.isArray(data.accounts))throw Error(tr('Réponse de gestion incomplète.'));
        this.tokens=data.tokens;this.pending=data.pending;this.clients=data.clients;this.serverAccounts=data.accounts;
        if(!listsOnly||!this.initialized){
          this.savedSettings=data.settings;this.serverAccounts=data.accounts;
          if(!this.initialized){this.configuredHaUrl=this.readHaPublicUrl();this.form={enabled:!!data.settings.enabled,account_ids:this.defaultAccountIds(data.settings),public_url:this.configuredHaUrl||data.settings.public_url||''};}
        }
        this.initialized=true;this.denied=false;
      },
      async reload(silent=false,background=false){return this.run(()=>this.api('mcp-admin'),data=>this.applyState(data,silent===true),silent===true,background===true);},
      resetSettings(){if(!this.busy){this.configuredHaUrl=this.readHaPublicUrl();this.form={enabled:!!this.savedSettings.enabled,account_ids:this.defaultAccountIds(this.savedSettings),public_url:this.configuredHaUrl||this.savedSettings.public_url||''};}},
      async saveSettings(){
        if(this.form.enabled&&!this.selectedAccountIds.length){this.error=tr('Sélectionnez au moins un appareil à partager.');return;}
        const body={enabled:!!this.form.enabled,account_ids:[...this.selectedAccountIds],account_id:this.selectedAccountIds[0],public_url:this.configuredHaUrl||this.form.public_url.trim()};
        const ok=await this.run(()=>this.api('mcp-admin','PUT',body),()=>{this.notice=tr('Réglages enregistrés.');});
        if(ok)await this.run(()=>this.api('mcp-admin'),data=>this.applyState(data),true);
      },
      defaultAccountIds(settings){
        if(Array.isArray(settings.account_ids)&&(settings.account_ids.length||settings.account_selection_configured!==false))return [...settings.account_ids];
        return this.currentAccountId?[this.currentAccountId]:[];
      },
      tokenAccountIds(row){return Array.isArray(row.account_ids)?row.account_ids:(row.account_id?[row.account_id]:[]);},
      accountNames(ids){return ids.map(id=>this.accountLabel(id)).join(', ');},
      startEditingAccounts(row){
        if(this.busy||row.revoked||row.id==='configured')return;
        this.editTokenId=row.id;this.editAccountIds=[...this.tokenAccountIds(row)];this.error='';this.notice='';
      },
      cancelEditAccounts(){this.editTokenId='';this.editAccountIds=[];},
      async saveTokenAccounts(row){
        if(this.editTokenId!==row.id||row.revoked||row.id==='configured')return;
        const accountIds=[...new Set(this.editAccountIds)];
        if(!accountIds.length){this.error=tr('Sélectionnez au moins un appareil autorisé.');return;}
        const ok=await this.run(()=>this.api('mcp-admin/tokens/'+encodeURIComponent(row.id)+'/accounts','PUT',{account_ids:accountIds}),()=>{
          this.cancelEditAccounts();this.notice=tr('Appareils autorisés mis à jour pour cette connexion.');
        });
        if(ok)await this.reload(true);
      },
      clearToken(){this.newToken='';this.tokenExpires=null;},
      async createToken(){
        if(!this.tokenLabel.trim()||!this.selectedAccountIds.length){this.error=tr('Indiquez un nom et sélectionnez au moins un appareil.');return;}
        this.clearToken();
        const ok=await this.run(()=>this.api('mcp-admin/tokens','POST',{label:this.tokenLabel.trim(),account_ids:[...this.selectedAccountIds],account_id:this.selectedAccountIds[0]}),data=>{
          if(!data||typeof data.token!=='string'||!data.token)throw Error(tr('Clé de connexion non reçue.'));
          this.newToken=data.token;this.tokenExpires=data.expires_at;this.tokenLabel='';this.notice=tr('Copiez cette clé maintenant : elle ne sera plus affichée ensuite.');
        });
        if(ok)await this.reload(true);
      },
      async revokeToken(row){
        const ok=await this.run(()=>this.api('mcp-admin/tokens/'+encodeURIComponent(row.id),'DELETE'),()=>{this.clearToken();if(row.id==='configured')this.savedSettings={...this.savedSettings,configured_token_active:false};this.notice=tr('Connexion révoquée.');});
        if(ok)await this.reload(true);
      },
      async removeClient(row){
        const ok=await this.run(()=>this.api('mcp-admin/clients/'+encodeURIComponent(row.client_id),'DELETE'),()=>{this.notice=tr('Client retiré et accès révoqués.');});
        if(ok)await this.reload(true);
      },
      async decide(row,approved){
        if(approved&&!this.selectedAccountIds.length){this.error=tr('Sélectionnez au moins un appareil à autoriser.');return;}
        const ok=await this.run(()=>this.api('mcp-admin/decisions/'+encodeURIComponent(row.id),'POST',{approved,...(approved?{account_ids:[...this.selectedAccountIds],account_id:this.selectedAccountIds[0]}:{})}),()=>{this.notice=approved?tr('Accès autorisé.'):tr('Demande refusée.');});
        if(ok)await this.reload(true);
      },
      async testConnection(){
        this.connectionResult='';
        await this.run(()=>this.api('mcp-admin/test','POST',{}),data=>{
          this.connectionResult=(data.ok?'Connexion publique vérifiée. ':'Connexion publique non confirmée. ')+(typeof data.detail==='string'?data.detail:'');
        });
      },
      clearPreview(){if(this.previewUrl)global.URL.revokeObjectURL(this.previewUrl);this.previewUrl='';this.previewWarnings=[];this.previewErrors=[];},
      async chooseFile(event){
        const seq=++this.fileSequence;this.documentText='';this.fileName='';this.clearPreview();this.error='';
        const file=event.target?.files?.[0];if(!file){this.fileLoading=false;return;}
        if(file.size>MAX_FILE){this.error=tr('Choisissez un fichier de 32 Mio maximum.');this.fileLoading=false;return;}
        this.fileLoading=true;
        try{
          // Keep the original BOM and reject invalid UTF-8 rather than replacing bytes.
          const text=typeof file.arrayBuffer==='function'?new TextDecoder('utf-8',{fatal:true,ignoreBOM:true}).decode(await file.arrayBuffer()):await file.text();
          if(!this.alive||seq!==this.fileSequence)return;
          if(new TextEncoder().encode(text).length>MAX_FILE)throw Error(tr('Choisissez un fichier de 32 Mio maximum.'));
          const document=JSON.parse(text.replace(/^\uFEFF/u,''));
          if(!document||typeof document!=='object'||Array.isArray(document))throw Error(tr('Ce fichier doit contenir un tableau de bord JSON.'));
          this.documentText=text;this.fileName=file.name;this.backupName=file.name.replace(/\.json$/iu,'').slice(0,80);
        }catch(error){if(this.alive&&seq===this.fileSequence)this.error=error instanceof SyntaxError?tr('Ce fichier JSON est illisible.'):error.message;}
        finally{if(this.alive&&seq===this.fileSequence)this.fileLoading=false;}
      },
      async importBackup(){
        if(!this.canImport){this.error=tr('Choisissez un fichier, un nom et connectez-vous avec votre compte appairé.');return;}
        await this.run(()=>this.api('mcp-admin/backups/import','POST',{account_id:this.effectiveAccountId,name:this.backupName.trim(),document:this.documentText}),()=>{this.notice=tr('Copie du tableau de bord importée dans le compte courant.');});
      },
      safeSvg(svg){
        if(typeof svg!=='string'||svg.length>1024*1024||/<!DOCTYPE|<!ENTITY|<\?(?!xml(?:\s|\?>))/iu.test(svg))throw Error(tr('Aperçu reçu non pris en charge.'));
        const tree=new DOMParser().parseFromString(svg,'image/svg+xml');
        if(tree.querySelector('parsererror')||tree.documentElement.localName!=='svg'||tree.documentElement.namespaceURI!=='http://www.w3.org/2000/svg')throw Error(tr('Aperçu reçu illisible.'));
        const tags=new Set(['svg','title','desc','rect','text','line','circle','path','g']);
        const attrs=new Set(['xmlns','width','height','viewBox','x','y','x1','y1','x2','y2','cx','cy','r','rx','d','fill','stroke','stroke-width','font-size','data-schematic']);
        for(const node of tree.querySelectorAll('*')){
          if(node.namespaceURI!=='http://www.w3.org/2000/svg'||!tags.has(node.localName))throw Error(tr('Aperçu reçu non pris en charge.'));
          for(const attribute of node.attributes)if(!attrs.has(attribute.name)||/url\s*\(|javascript:|https?:|data:/iu.test(attribute.value)&&attribute.name!=='xmlns')throw Error(tr('Aperçu reçu non pris en charge.'));
        }
        return svg;
      },
      async previewDashboard(){
        this.clearPreview();
        if(!this.documentText||!this.selectedProject){this.error=tr('Choisissez un fichier et une base DBC enregistrée.');return;}
        const width=Number(this.previewWidth);
        if(!Number.isInteger(width)||width<320||width>1600){this.error=tr('Choisissez une largeur de 320 à 1600 pixels.');return;}
        const fileSeq=this.fileSequence;
        await this.run(()=>this.api('mcp-admin/preview','POST',{project_id:this.selectedProject.id,revision:this.selectedProject.revision,
          document:JSON.parse(this.documentText.replace(/^\uFEFF/u,'')),width,...(this.pageId.trim()?{page_id:this.pageId.trim()}:{})}),data=>{
          if(fileSeq!==this.fileSequence)return;
          this.previewWarnings=Array.isArray(data.warnings)?data.warnings:[];
          this.previewErrors=Array.isArray(data.validation?.errors)?data.validation.errors:[];
          if(data.svg)this.previewUrl=global.URL.createObjectURL(new Blob([this.safeSvg(data.svg)],{type:'image/svg+xml'}));
          else if(!this.previewErrors.length)this.previewErrors=[tr('Aucun aperçu disponible pour ce document.')];
        });
      },
      displayDate(value){if(!value)return tr('Sans échéance');const date=new Date(typeof value==='number'?value*1000:value);return Number.isNaN(date.getTime())?tr('Échéance inconnue'):date.toLocaleString(globalThis.C4I18n?.state.locale || 'en');},
      accountLabel(id){return this.accountChoices.find(a=>a.id===id)?.device_name||id;}
    },
    template:`<section class="mcp-panel">
      <div class="section-title"><div><p class="eyebrow">{{ tr("ASSISTANT IA" ) }}</p><h1>{{ tr("Connexion MCP" ) }}</h1></div><button @click="reload()" :disabled="busy">{{ tr("Actualiser" ) }}</button></div>
      <p class="muted">{{ tr("Une seule connexion MCP peut lire les bases DBC, captures et tableaux de bord des appareils explicitement sélectionnés et déposer des brouillons. Vous seul pouvez les accepter dans Home Assistant. Aucun envoi de trame au véhicule." ) }}</p>
      <p v-if="error" role="alert" class="notice">{{tr(error)}}</p><p v-if="notice" role="status" class="success">{{tr(notice)}}</p>
      <template v-if="!denied">
      <div class="actions" role="tablist" :aria-label="tr('Connexion de l’assistant')" style="margin-bottom:16px">
        <button id="mcp-oauth-tab" role="tab" :aria-selected="section==='oauth'" aria-controls="mcp-oauth-panel" :class="{primary:section==='oauth'}" :tabindex="section==='oauth'?0:-1" @click="selectSection('oauth')" @keydown.right.prevent="selectSection('advanced',$event)" @keydown.left.prevent="selectSection('advanced',$event)">{{ tr("Connexion OAuth" ) }}</button>
        <button id="mcp-advanced-tab" role="tab" :aria-selected="section==='advanced'" aria-controls="mcp-advanced-panel" :class="{primary:section==='advanced'}" :tabindex="section==='advanced'?0:-1" @click="selectSection('advanced')" @keydown.right.prevent="selectSection('oauth',$event)" @keydown.left.prevent="selectSection('oauth',$event)">{{ tr("Avancé" ) }}</button>
      </div>
      <div id="mcp-oauth-panel" role="tabpanel" aria-labelledby="mcp-oauth-tab" v-show="section==='oauth'">
      <form class="panel" style="display:grid;grid-template-columns:minmax(0,1fr);gap:12px" @submit.prevent="saveSettings">
        <h2>{{ tr("1. Activer l’accès" ) }}</h2>
        <p class="muted">{{ tr("Choisissez les appareils accessibles aux nouvelles connexions, puis enregistrez. Les autorisations existantes ne sont pas modifiées automatiquement ; vous pouvez les modifier séparément ci-dessous." ) }}</p>
        <fieldset :disabled="busy"><legend>{{ tr("Appareils accessibles à la connexion MCP" ) }}</legend>
          <label v-for="account in accountChoices" :key="account.id"><input type="checkbox" v-model="form.account_ids" :value="account.id"> {{account.device_name}}</label>
          <p v-if="!accountChoices.length" class="muted">{{ tr("Aucun appareil appairé disponible." ) }}</p>
        </fieldset>
        <p v-if="!selectedAccountIds.length" class="notice" role="status">{{ tr("Sélectionnez au moins un appareil pour activer le MCP ou autoriser une connexion." ) }}</p>
        <p v-else class="muted">{{ tr("Appareils sélectionnés :" ) }} {{selectedAccountNames}}{{ tr(". Un nouvel appareil appairé ne sera pas ajouté automatiquement." ) }}</p>
        <p v-if="initialized" role="status"><strong>{{ tr("État enregistré :" ) }} {{savedSettings.enabled?tr('Activé'):tr('Désactivé')}}</strong></p>
        <label><input type="checkbox" v-model="form.enabled" :disabled="busy"> {{ tr("Activer l’accès MCP à CANorama" ) }}</label>
        <p v-if="initialized&&form.enabled!==!!savedSettings.enabled" class="muted">{{ tr("Cette modification n’est pas encore enregistrée." ) }}</p>
        <p v-if="!form.public_url" class="notice">{{ tr("Aucune adresse réseau n’est disponible. Vérifiez les réglages réseau de Home Assistant ou renseignez-la dans l’onglet Avancé." ) }}</p>
        <div class="actions"><button class="primary" :disabled="busy||!initialized||(form.enabled&&!selectedAccountIds.length)">{{ tr("Enregistrer" ) }}</button><button type="button" @click="resetSettings" :disabled="busy">{{ tr("Annuler les modifications" ) }}</button></div>
      </form>
      <section class="panel"><h2>{{ tr("2. Connecter Codex" ) }}</h2><p v-if="!endpoint" class="muted">{{ tr("Enregistrez d’abord l’accès ci-dessus. Si l’adresse manque, ouvrez l’onglet Avancé." ) }}</p><template v-else>
        <h3>{{ tr("OAuth recommandé — sans clé personnelle" ) }}</h3>
        <ol><li>{{ tr("Ajoutez une seule fois cette adresse de connexion MCP dans Codex." ) }}</li><li>{{ tr("Lancez l’authentification proposée par Codex." ) }}</li><li>{{ tr("Revenez dans Home Assistant et approuvez la demande ci-dessous pour les appareils sélectionnés." ) }}</li></ol>
        <label>{{ tr("Adresse de connexion" ) }}<input :value="endpoint" readonly @focus="$event.target.select()"></label>
        <p v-if="!savedSettings.oauth_available" class="muted">{{ tr("L’authentification OAuth n’est pas encore disponible pour les réglages enregistrés. Vérifiez les réglages réseau dans l’onglet Avancé avant de réessayer." ) }}</p>
        <label>{{ tr("Configuration Codex à copier" ) }}<textarea :value="codexConfig" readonly rows="4" @focus="$event.target.select()"></textarea></label>
        <p class="muted">{{ tr("Toute connexion autorisée peut lire uniquement les appareils sélectionnés. Chaque brouillon vise un seul appareil choisi explicitement. Aucune proposition n’est appliquée automatiquement." ) }}</p>
        <p class="muted">{{ tr("Aucune clé à créer ni variable à configurer : autorisez simplement la connexion depuis Home Assistant." ) }}</p>
      </template></section>
      <section class="panel"><h2>{{ tr("Demandes d’autorisation" ) }}</h2><p class="muted">{{ tr("Chaque autorisation donne uniquement accès aux appareils cochés ci-dessus :" ) }} {{selectedAccountNames||tr('aucun appareil')}}{{ tr(". Vérifiez le nom du client et son adresse de retour." ) }}</p><p v-if="!pending.length" class="muted">{{ tr("Aucune demande en attente." ) }}</p>
        <article class="pairing-card" v-for="item in pending" :key="item.id"><div><strong>{{item.client_name}}</strong><p>{{item.redirect_uri}}</p><small>{{ tr("Expire le" ) }} {{displayDate(item.expires_at)}}</small><p>{{ tr("Lecture et dépôt de brouillons inclus. L’acceptation reste réservée à Home Assistant." ) }}</p></div><div class="actions"><button class="primary" @click="decide(item,true)" :disabled="busy||!selectedAccountIds.length">{{ tr("Autoriser ces appareils" ) }}</button><button @click="decide(item,false)" :disabled="busy">{{ tr("Refuser" ) }}</button></div></article>
      </section>
      <section class="panel"><h2>{{ tr("Connexions existantes" ) }}</h2><p class="muted">{{ tr("Modifier les appareils d’une connexion existante change uniquement ses autorisations, pas la sélection des nouvelles connexions." ) }}</p>
        <p v-if="!tokens.length" class="muted">{{ tr("Aucune connexion enregistrée." ) }}</p>
        <article class="pairing-card" v-for="item in tokens" :key="item.id"><div><strong>{{item.label||tr('Connexion')}}</strong><p>{{accountNames(tokenAccountIds(item))||tr('Aucun appareil')}} · {{item.revoked?tr('Révoquée'):displayDate(item.expires_at)}}</p><small>{{ tr("Lecture et dépôt de brouillons ; chaque brouillon a un seul appareil cible." ) }}</small>
          <p v-if="item.id==='configured'" class="muted">{{ tr("Cette clé de configuration reste mono-appareil. Créez une connexion OAuth ou une nouvelle clé pour partager plusieurs appareils." ) }}</p>
          <fieldset v-if="editTokenId===item.id" :disabled="busy"><legend>{{ tr("Appareils autorisés" ) }}</legend>
            <label v-for="account in accountChoices" :key="account.id"><input type="checkbox" v-model="editAccountIds" :value="account.id"> {{account.device_name}}</label>
            <p v-if="!editAccountIds.length" class="notice">{{ tr("Sélectionnez au moins un appareil." ) }}</p>
            <div class="actions"><button type="button" @click="saveTokenAccounts(item)" :disabled="busy||!editAccountIds.length">{{ tr("Enregistrer les appareils" ) }}</button><button type="button" @click="cancelEditAccounts" :disabled="busy">{{ tr("Annuler" ) }}</button></div>
          </fieldset>
        </div><div class="actions"><button v-if="item.id!=='configured'&&editTokenId!==item.id" type="button" @click="startEditingAccounts(item)" :disabled="busy||item.revoked">{{ tr("Appareils autorisés" ) }}</button><button class="danger" @click="revokeToken(item)" :disabled="busy||item.revoked">{{ tr("Révoquer" ) }}</button></div></article>
      </section>
      </div>
      <div id="mcp-advanced-panel" role="tabpanel" aria-labelledby="mcp-advanced-tab" v-show="section==='advanced'">
      <p class="muted">{{ tr("Ces réglages et outils sont facultatifs. Pour connecter votre assistant sans clé manuelle, utilisez l’onglet Connexion OAuth." ) }}</p>
      <form class="panel" @submit.prevent="saveSettings"><h2>{{ tr("Réglages réseau avancés" ) }}</h2>
        <label>{{ tr("Adresse publique de Home Assistant" ) }}<input v-model="form.public_url" type="url" :placeholder="tr('https://ma-maison.example')" :readonly="!!configuredHaUrl" :disabled="busy"></label>
        <p v-if="configuredHaUrl" class="muted">{{ tr("Adresse issue des réglages actuels de Home Assistant. Aucun réglage Home Assistant n’est modifié ici." ) }}</p>
        <p v-else class="muted">{{ tr("Vérifiez l’URL externe dans les réglages réseau de Home Assistant ou saisissez son origine HTTPS publique. Ce formulaire ne change pas les réglages Home Assistant." ) }}</p>
        <div class="actions"><button class="primary" :disabled="busy||!initialized||(form.enabled&&!selectedAccountIds.length)">{{ tr("Enregistrer" ) }}</button><button type="button" @click="resetSettings" :disabled="busy">{{ tr("Annuler les modifications" ) }}</button></div>
        <button type="button" @click="testConnection" :disabled="busy||!endpoint">{{ tr("Tester la connexion publique" ) }}</button><p class="muted">{{ tr("Ce test contacte réellement votre adresse publique depuis Home Assistant." ) }}</p><p v-if="connectionResult" role="status">{{tr(connectionResult)}}</p>
      </form>
      <section class="panel"><h2>{{ tr("Connexion par clé personnelle" ) }}</h2><p>{{ tr("Alternative facultative à OAuth. Créez une clé ci-dessous, puis suivez ces étapes sur le PC où fonctionne Codex." ) }}</p>${manualKeyGuide}</section>
      <section class="panel"><h2>{{ tr("Clés de connexion (facultatif)" ) }}</h2><p class="muted">{{ tr("Aucune clé à créer si vous utilisez la connexion OAuth. Chaque clé autorisée inclut la lecture et le dépôt de brouillons, jamais leur acceptation automatique." ) }}</p><p>{{ tr("Appareils sélectionnés :" ) }} {{selectedAccountNames||tr('aucun appareil')}}.</p><button type="button" @click="selectSection('oauth')">{{ tr("Choisir les appareils" ) }}</button><form class="actions" @submit.prevent="createToken"><label>{{ tr("Nom de la connexion" ) }}<input v-model="tokenLabel" maxlength="80" :placeholder="tr('Codex personnel')" :disabled="busy"></label><button :disabled="busy||!selectedAccountIds.length||!tokenLabel.trim()">{{ tr("Créer une clé pour ces appareils" ) }}</button></form>
        <div v-if="newToken" class="notice"><strong>{{ tr("Copiez cette clé maintenant. Elle n’est affichée qu’une fois." ) }}</strong><input :value="newToken" readonly :aria-label="tr('Nouvelle clé de connexion')" autocomplete="off" spellcheck="false" @focus="$event.target.select()"><p v-if="tokenExpires">{{ tr("Expire le" ) }} {{displayDate(tokenExpires)}}</p><h3>{{ tr("La clé est créée : que faire maintenant ?" ) }}</h3>${manualKeyGuide}<button @click="clearToken">{{ tr("Masquer et oublier la clé" ) }}</button></div>
        <article v-if="savedSettings.configured_token_active&&!tokens.some(t=>t.id==='configured')" class="pairing-card"><span>{{ tr("Clé définie dans Home Assistant" ) }}</span><button class="danger" @click="revokeToken({id:'configured'})" :disabled="busy">{{ tr("Révoquer" ) }}</button></article>
      </section>
      <section class="panel"><h2>{{ tr("Applications autorisées à demander un accès" ) }}</h2><p v-if="!clients.length" class="muted">{{ tr("Aucune application enregistrée." ) }}</p><article class="pairing-card" v-for="item in clients" :key="item.client_id"><div><strong>{{item.client_name}}</strong><p v-for="uri in item.redirect_uris" :key="uri">{{uri}}</p></div><button class="danger" @click="removeClient(item)" :disabled="busy">{{ tr("Retirer et révoquer" ) }}</button></article></section>
      <section class="panel"><h2>{{ tr("Tableau de bord local" ) }}</h2><p v-if="currentAccountId">{{ tr("Compte courant pour l’import :" ) }} <strong>{{currentAccountName}}</strong>.</p><p v-else class="notice">{{ tr("Connectez-vous avec votre compte appairé pour importer une copie." ) }}</p><p class="muted">{{ tr("Choisissez une copie JSON depuis votre ordinateur. Elle reste ici tant que vous ne demandez pas son importation ou son aperçu." ) }}</p>
        <label>{{ tr("Fichier JSON (32 Mio maximum)" ) }}<input type="file" accept=".json,application/json" @change="chooseFile" :disabled="busy"></label><p v-if="fileName">{{fileName}}</p><p v-if="fileLoading" role="status">{{ tr("Lecture du fichier…" ) }}</p>
        <label>{{ tr("Nom de la copie" ) }}<input v-model="backupName" maxlength="80" :disabled="busy"></label><button @click="importBackup" :disabled="busy||fileLoading||!canImport">{{ tr("Importer une copie dans le compte courant" ) }}</button>
        <h3>{{ tr("Aperçu représentatif" ) }}</h3><p class="muted">{{ tr("Schéma sans valeurs en direct, distinct de l’affichage Android. Les conditions et fenêtres flottantes ne sont pas exécutées." ) }}</p>
        <label>{{ tr("Base DBC enregistrée" ) }}<select v-model="projectId" :disabled="busy"><option value="">{{ tr("Choisir une base…" ) }}</option><option v-for="project in projects" :key="project.id" :value="project.id">{{project.title}} · {{project.bus}} · r{{project.revision}}</option></select></label>
        <label>{{ tr("Page (facultatif)" ) }}<input v-model="pageId" maxlength="128" :disabled="busy" :placeholder="tr('Page sélectionnée dans le fichier')"></label><label>{{ tr("Largeur de l’aperçu" ) }}<input type="number" v-model.number="previewWidth" min="320" max="1600" step="1" :disabled="busy"></label>
        <button @click="previewDashboard" :disabled="busy||fileLoading||!documentText||!projectId">{{ tr("Vérifier et afficher l’aperçu" ) }}</button>
        <ul v-if="previewErrors.length" class="notice"><li v-for="(message,i) in previewErrors" :key="i">{{tr(message)}}</li></ul><details v-if="previewWarnings.length"><summary>{{ tr("Limites et observations" ) }}</summary><ul><li v-for="(message,i) in previewWarnings" :key="i">{{tr(message)}}</li></ul></details>
        <img v-if="previewUrl" :src="previewUrl" :alt="tr('Aperçu représentatif du tableau de bord, sans valeurs en direct')" style="max-width:100%;height:auto">
      </section></div></template>
    </section>`
  };
})(globalThis);
