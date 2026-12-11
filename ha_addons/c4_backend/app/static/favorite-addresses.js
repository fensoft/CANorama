(function (global) {
  'use strict';
  const tr = value => globalThis.C4I18n ? globalThis.C4I18n.t(value) : value;
  const empty = () => ({name:'', address:'', enabled:true});
  global.C4FavoriteAddressesPanel = {
    props: {request:{type:Function,required:true}, refreshKey:{type:Number,default:0}},
    data: () => ({items:[], revision:0, form:empty(), editingId:'', busy:false, error:'', notice:'', alive:true, sequence:0}),
    mounted() { this.reload(); this.poll=setInterval(()=>this.reload(true),10000); },
    beforeUnmount() { this.alive=false; this.sequence++; if(this.poll)clearInterval(this.poll); },
    watch: {refreshKey() { this.reload(); }},
    methods: {
      async operation(work, apply, silent=false) {
        if (this.busy) return;
        const sequence=++this.sequence; this.busy=true; if(!silent){this.error=''; this.notice='';}
        try { const result=await work(); if(this.alive&&sequence===this.sequence) apply(result); }
        catch(error) { if(!silent&&this.alive&&sequence===this.sequence&&error.name!=='AbortError') this.error=error.message||tr('Opération impossible'); }
        finally { if(this.alive&&sequence===this.sequence) this.busy=false; }
      },
      validRow(row) { return row && typeof row.id==='string' && /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/.test(row.id) && typeof row.name==='string' && row.name.trim() && typeof row.address==='string' && row.address.trim() && typeof row.enabled==='boolean'; },
      async reload(silent=false) {
        await this.operation(()=>this.request('favorite-addresses'),data=>{
          if(!data||!Array.isArray(data.items)||data.items.length>200||!Number.isSafeInteger(data.revision)||data.revision<0||!data.items.every(this.validRow)) throw Error(tr('Réponse des adresses invalide'));
          this.items=data.items; this.revision=data.revision;
        },silent===true);
      },
      newAddress() { if(this.busy)return;this.editingId='';this.form=empty();this.error='';this.notice=''; },
      edit(row) { if(this.busy)return;this.editingId=row.id;this.form={name:row.name,address:row.address,enabled:row.enabled};this.error='';this.notice=''; },
      async save() {
        if(!this.form.name.trim()||!this.form.address.trim()){this.error=tr('Indiquez un nom et une adresse.');return;}
        const id=this.editingId,body={name:this.form.name.trim().replace(/\s+/gu,' '),address:this.form.address.trim().replace(/\s+/gu,' '),enabled:this.form.enabled};
        await this.operation(()=>this.request('favorite-addresses'+(id?'/'+encodeURIComponent(id):''),{method:id?'PUT':'POST',body:JSON.stringify(body),conflictMessage:tr('Ce nom est déjà utilisé dans ce compte. Choisissez un autre nom.')}),row=>{
          if(!this.validRow(row)||(id&&row.id!==id))throw Error(tr('Enregistrement non confirmé'));
          this.items=this.items.filter(item=>item.id!==row.id).concat([row]).sort((a,b)=>a.name.localeCompare(b.name,globalThis.C4I18n?.state.locale || 'en'));
          this.editingId=row.id;this.form={name:row.name,address:row.address,enabled:row.enabled};this.notice=tr('Adresse enregistrée.');
        });
      },
      async remove(row) {
        if(this.busy||!global.confirm(tr('Supprimer cette adresse favorite ?')))return;
        await this.operation(()=>this.request('favorite-addresses/'+encodeURIComponent(row.id),{method:'DELETE'}),()=>{
          this.items=this.items.filter(item=>item.id!==row.id);if(this.editingId===row.id){this.editingId='';this.form=empty();}this.notice=tr('Adresse supprimée.');
        });
      }
    },
    template: `<section class="favorite-addresses">
      <div class="section-title"><div><p class="eyebrow">{{ tr("DESTINATIONS DE L’AUTORADIO" ) }}</p><h1>{{ tr("Adresses favorites" ) }}</h1></div><button @click="reload" :disabled="busy">{{ tr("Actualiser" ) }}</button></div>
      <p class="muted">{{ tr("Adresses du compte sélectionné. Saisissez un nom facile à prononcer et une adresse : elles seront proposées dans CANorama pour choisir une destination." ) }}</p>
      <p v-if="error" role="alert" class="notice">{{tr(error)}}</p><p v-if="notice" role="status" class="success">{{tr(notice)}}</p>
      <div class="favorite-addresses-grid">
        <div class="panel favorite-addresses-list"><div class="section-title"><h2>{{n(items.length)}} {{ tr("adresse(s)" ) }}</h2><button @click="newAddress" :disabled="busy">{{ tr("＋ Nouvelle adresse" ) }}</button></div>
          <p v-if="!items.length" class="muted">{{ tr("Aucune adresse pour le moment. Ajoutez la première dans le formulaire." ) }}</p>
          <article v-for="item in items" :key="item.id" class="favorite-address-card" :class="{selected:editingId===item.id}">
            <div class="favorite-address-heading"><strong>{{item.name}}</strong><span class="badge" v-if="!item.enabled">{{ tr("Masquée" ) }}</span></div>
            <p>{{item.address}}</p><div class="actions"><button @click="edit(item)" :disabled="busy">{{ tr("Modifier" ) }}</button><button class="danger" @click="remove(item)" :disabled="busy">{{ tr("Supprimer" ) }}</button></div>
          </article>
        </div>
        <form class="panel favorite-address-form" @submit.prevent="save"><h2>{{editingId?tr('Modifier l’adresse'):tr('Nouvelle adresse')}}</h2>
          <label>{{ tr("Nom à afficher et à prononcer" ) }}<input v-model.trim="form.name" maxlength="80" required :placeholder="tr('Exemple : Garage')" :disabled="busy"></label>
          <label>{{ tr("Adresse ou lieu à rechercher" ) }}<textarea v-model.trim="form.address" maxlength="500" required :placeholder="tr('Rue, code postal, ville')" :disabled="busy"></textarea></label>
          <label class="favorite-address-toggle"><input type="checkbox" v-model="form.enabled" :disabled="busy"> {{ tr("Proposer cette adresse dans l’autoradio" ) }}</label>
          <p class="muted">{{ tr("Pas de lien de connexion ni de clé API. Exemple vocal : « va à mon favori Garage »." ) }}</p>
          <button type="submit" class="primary" :disabled="busy">{{busy?tr('En cours…'):tr('Enregistrer')}}</button>
        </form>
      </div>
    </section>`
  };
})(globalThis);
