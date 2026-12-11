"""Real Windows TCP/HTTP integration; no dependencies, no attached hardware."""
import base64, gzip, hashlib, http.client, io, json, os, socket, subprocess, tempfile, time, unittest
from pathlib import Path
ESP=Path(__file__).resolve().parents[1]
DBC=b'VERSION "test"\nBO_ 54 BUTTON: 2 BSI\n SG_ VALUE : 0|8@1+ (1,0) [0|255] "" XXX\n'

class Integration(unittest.TestCase):
    def test_localization_asset_is_served_by_native_host(self):
        status, body, headers = self.http('GET', '/i18n.js')
        self.assertEqual(status, 200)
        self.assertIn(b'CANI18n', body)
        self.assertIn(b'backendDiagnostic', body)
        self.assertIn(b'/i18n.js', self.http('GET', '/')[1])

    def test_multiple_plugins_are_independent_and_survive_restart(self):
        s,f,h=self.connect();self.assertEqual(h['esp_plugins_version'],2)
        while json.loads(f.readline())['type']!='ready':pass
        def command(type,plugin_id='default',**fields):
            f.write((json.dumps(dict(type=type,rid='multi',plugin_id=plugin_id,**fields))+'\n').encode())
            while True:
                line=f.readline();self.assertLessEqual(len(line),2049);r=json.loads(line)
                if r.get('rid')=='multi':return r
        def upload(plugin_id,name):
            raw=json.dumps(dict(version=1,op='replace',name=name,transmit=[])).encode()
            digest=hashlib.sha256(raw).hexdigest()
            self.assertEqual(command('plugin_begin',plugin_id,hash=digest,size=len(raw))['offset'],0)
            self.assertEqual(command('plugin_chunk',plugin_id,offset=0,data=base64.b64encode(raw).decode())['offset'],len(raw))
            self.assertEqual(command('plugin_commit',plugin_id)['plugin']['hash'],digest)
            return digest
        first=upload('default','CDCEmu');second=upload('another','Another')
        self.assertEqual(command('plugin_info')['hash'],first)
        self.assertEqual(command('plugin_info','another')['hash'],second)
        self.assertTrue(command('plugin_run',enabled=True)['plugin']['enabled'])
        self.assertTrue(command('plugin_run','another',enabled=True)['plugin']['enabled'])
        second=upload('another','Renamed')
        self.assertTrue(command('plugin_info')['enabled'])
        self.assertFalse(command('plugin_info','another')['enabled'])
        page=command('plugin_list',offset=0,limit=1)
        self.assertEqual([x['plugin_id'] for x in page['plugins']],['default']);self.assertFalse(page['eof'])
        page=command('plugin_list',offset=1,limit=1)
        self.assertEqual(page['plugins'][0]['name'],'Renamed');self.assertTrue(page['eof'])
        self.assertEqual(command('plugin_delete')['type'],'ack')
        self.assertEqual(command('plugin_info','another')['hash'],second)
        f.close();s.close();self.stop();self.start();s,f,h=self.connect()
        while json.loads(f.readline())['type']!='ready':pass
        self.assertEqual(h['plugin_count'],1)
        self.assertEqual(command('plugin_info')['size'],0)
        self.assertEqual(command('plugin_info','another')['hash'],second)
        self.assertEqual(command('plugin_delete','another')['type'],'ack')
        self.assertEqual(command('plugin_list')['total'],0)
        f.close();s.close()
    def test_esp_plugin_json_chunks_execution_and_restart(self):
        # Stable ESP-owned protocol scenario; no Android checkout is required.
        profile=json.loads((ESP/'tests/fixtures/cdc-plugin.json').read_text(encoding='utf-8'))
        raw=json.dumps(profile,separators=(',',':'),ensure_ascii=False).encode()
        digest=hashlib.sha256(raw).hexdigest()
        s,f,h=self.connect();self.assertTrue(h['esp_plugins'])
        while json.loads(f.readline())['type']!='ready':pass
        def command(**request):
            f.write((json.dumps(dict(rid='plugin-test',**request))+'\n').encode())
            while True:
                line=f.readline();self.assertLessEqual(len(line),2049)
                result=json.loads(line)
                if result.get('rid')=='plugin-test':return result
        self.assertEqual(command(type='plugin_begin',hash=digest,size=len(raw))['offset'],0)
        for off in range(0,len(raw),768):
            block=raw[off:off+768]
            self.assertEqual(command(type='plugin_chunk',offset=off,data=base64.b64encode(block).decode())['offset'],off+len(block))
        info=command(type='plugin_commit')['plugin']
        self.assertEqual(info['hash'],digest);self.assertEqual(info['emissions'],6)
        self.assertFalse(info['enabled'])
        recovered=b''
        while len(recovered)<len(raw):
            part=command(type='plugin_get',hash=digest,offset=len(recovered),length=768)
            recovered+=base64.b64decode(part['data'])
            self.assertEqual(part['eof'],len(recovered)==len(raw))
        self.assertEqual(recovered,raw)
        # Library playback simulates vehicle RX; plugin replies must remain TX.
        models=json.loads((ESP/'examples/cdcemu-vehicle-inputs.json').read_text(encoding='utf-8'))
        self.assertEqual(self.http('POST','/api/presets',models)[0],200)
        for index in range(2):self.assertEqual(self.http('POST','/api/replay',dict(index=index,period_ms=500))[0],200)
        self.assertTrue(command(type='plugin_run',enabled=True)['plugin']['enabled'])
        path=Path(self.tmp.name)/'esp-plugin.json';saved=path.read_bytes()
        time.sleep(1.2)
        self.assertGreaterEqual(int(command(type='plugin_info')['sent']),15)
        cursor='0';saw_tx=False
        for _ in range(16):
            page=command(type='plugin_log',boot=h['boot'],after=cursor,limit=4)
            self.assertEqual(page['type'],'plugin_log');self.assertEqual(page['plugin_id'],'default')
            saw_tx=saw_tx or any(x['event']=='tx' for x in page['events'])
            cursor=page['next']
            if saw_tx or cursor==page['latest']:break
        self.assertTrue(saw_tx,'plugin-specific TX journal is readable within the wire limit')
        monitor=self.getjson('/api/frames?after=0&limit=200')['frames']
        self.assertTrue(any(x['id'] in (54,305) and x['direction']=='rx' for x in monitor))
        self.assertTrue(any(x['id'] in (354,418,482,416,1329,226) and x['direction']=='tx' for x in monitor))
        self.assertEqual(path.read_bytes(),saved,'ticks never write plugin storage')
        models[0]['data']='0000000000000000'
        self.assertEqual(self.http('POST','/api/presets',models)[0],200)
        self.assertEqual(self.http('POST','/api/replay',dict(index=0,period_ms=500))[0],200)
        time.sleep(.1);count=command(type='plugin_info')['sent'];time.sleep(.2)
        self.assertEqual(command(type='plugin_info')['sent'],count,'sleep stops every CDC emission')
        self.assertEqual(self.http('POST','/api/replay',dict(stop=True))[0],200)
        f.close();s.close();self.stop();self.start()
        s,f,h=self.connect()
        while json.loads(f.readline())['type']!='ready':pass
        self.assertEqual(h['plugin']['hash'],digest);self.assertTrue(h['plugin']['enabled'])
        time.sleep(.15);self.assertEqual(command(type='plugin_info')['sent'],'0','no cached RX after reboot')
        self.assertFalse(command(type='plugin_run',enabled=False)['plugin']['enabled'])
        f.close();s.close()
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory(prefix='can-bridge-')
        self.start()
    def start(self):
        self.proc=subprocess.Popen([os.environ.get('CAN_BRIDGE_EXE',str(ESP/'build-native/can-bridge.exe')),'--data',self.tmp.name,'--web','0','--tcp','0','--capacity','8','--bind','127.0.0.1'],stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True)
        line=self.proc.stdout.readline()
        self.assertTrue(line, self.proc.stderr.read() if self.proc.poll() is not None else 'No startup line')
        self.ports=json.loads(line)
    def stop(self):
        self.proc.terminate();self.proc.communicate(timeout=10)
    def tearDown(self):
        self.stop();self.tmp.cleanup()
    def http(self,method,path,body=None,headers=None):
        conn=http.client.HTTPConnection('127.0.0.1',self.ports['http'],timeout=5)
        if body is not None and not isinstance(body,bytes):body=json.dumps(body).encode()
        conn.request(method,path,body,headers or {})
        r=conn.getresponse();data=r.read();result=(r.status,data,dict(r.getheaders()));conn.close();return result
    def getjson(self,path):
        code,data,_=self.http('GET',path);self.assertEqual(code,200,data);return json.loads(data)
    def connect(self,after='0',boot=''):
        s=socket.create_connection(('127.0.0.1',self.ports['tcp']),timeout=5)
        f=s.makefile('rwb',buffering=0)
        f.write((json.dumps(dict(type='hello',version=1,boot=boot,after=after))+'\n').encode())
        hello=json.loads(f.readline());self.assertEqual(hello['type'],'hello');return s,f,hello
    def test_capture_gzip_recovery_chunks_and_explicit_deletion(self):
        name='can-'+('a'*32)+'-0000000000000001.jsonl.gz'
        raw=b''.join((json.dumps(dict(type='can',boot='previous-boot',seq=str(n),timestamp_us=str(n*1000),bus='Confort',id=42,extended=False,dlc=8,data=os.urandom(8).hex().upper(),direction='rx',historical=True))+'\n').encode() for n in range(150))
        zipped=gzip.compress(raw);digest=hashlib.sha256(zipped).hexdigest()
        path=Path(self.tmp.name)/name;path.write_bytes(zipped)
        s,f,h=self.connect();self.assertTrue(h['capture_gzip'])
        while json.loads(f.readline())['type']!='ready':pass
        def command(**request):
            f.write((json.dumps(dict(rid='capture-test',**request))+'\n').encode())
            line=f.readline();self.assertLessEqual(len(line),2049);return json.loads(line)
        meta=command(type='capture_next');self.assertEqual(meta['name'],name);self.assertEqual(meta['sha256'],digest)
        self.assertEqual(command(type='capture_get',name='../dbc.json',offset=0,length=768)['type'],'error')
        self.assertEqual(command(type='capture_get',name=name,offset=0,length=769)['type'],'error')
        recovered=b''
        while len(recovered)<len(zipped):
            off=len(recovered);block=command(type='capture_get',name=name,offset=off,length=768)
            self.assertEqual(block['name'],name);self.assertEqual(block['offset'],off)
            data=base64.b64decode(block['data']);self.assertTrue(0<len(data)<=768);recovered+=data
            self.assertEqual(block['eof'],len(recovered)==len(zipped))
            self.assertEqual(command(type='ping')['type'],'pong')
        self.assertEqual(gzip.decompress(recovered),raw);self.assertTrue(path.exists())
        f.close();s.close();self.stop();self.start() # no consumption/deletion on disconnect or reboot
        s,f,h=self.connect()
        while json.loads(f.readline())['type']!='ready':pass
        self.assertEqual(command(type='capture_next')['sha256'],digest)
        self.assertEqual(command(type='capture_delete',name=name,sha256='0'*64)['type'],'error');self.assertTrue(path.exists())
        self.assertEqual(command(type='capture_delete',name=name,sha256=digest)['type'],'ack');self.assertFalse(path.exists())
        self.assertTrue(command(type='capture_next')['eof']);f.close();s.close()
    def test_ring_backlog_dates_gap_and_keys(self):
        for n in range(12):
            code,_,_=self.http('POST','/api/send',dict(bus='Confort',id=54,extended=False,dlc=2,data=f'{n:02X}AB'))
            self.assertEqual(code,200)
        s,f,h=self.connect();self.assertEqual(h['oldest'],'5');self.assertEqual(h['lost'],'4')
        frames=[]
        while True:
            msg=json.loads(f.readline())
            if msg['type']=='ready':break
            if msg['type']=='can':frames.append(msg)
        self.assertEqual([x['seq'] for x in frames],list(map(str,range(5,13))))
        self.assertTrue(all(x['historical'] for x in frames))
        self.assertTrue(all(int(h['clock_us'])>=int(x['timestamp_us']) for x in frames))
        f.write(b'{"type":"received","seq":"12"}\n{"type":"keys","rid":"k","value":15}\n')
        self.assertEqual(json.loads(f.readline())['value'],15)
        f.close();s.close()
        for _ in range(30):
            if self.getjson('/api/status')['keys']==0:break
            time.sleep(.02)
        self.assertEqual(self.getjson('/api/status')['keys'],0)
        s,f,h2=self.connect('12',h['boot']);self.assertEqual(json.loads(f.readline())['type'],'ready');f.close();s.close()
    def test_dbc_gzip_hash_transfer_integrity_and_restart(self):
        zipped=gzip.compress(DBC,mtime=123);digest=hashlib.sha256(DBC).hexdigest()
        code,data,_=self.http('POST','/api/dbc',zipped,{'X-DBC-Hash':digest,'X-DBC-Size':str(len(DBC))})
        self.assertEqual(code,200,data)
        s,f,h=self.connect();self.assertEqual(h['dbc']['hash'],digest)
        while json.loads(f.readline())['type']!='ready':pass
        f.write(b'{"type":"dbc_get","rid":"get","offset":0,"length":768}\n')
        chunk=json.loads(f.readline());self.assertEqual(base64.b64decode(chunk['data']),zipped)
        f.write((json.dumps(dict(type='dbc_begin',rid='b',hash='0'*64,size=len(DBC),compressed=len(zipped)))+'\n').encode());self.assertEqual(json.loads(f.readline())['type'],'ack')
        f.write((json.dumps(dict(type='dbc_chunk',rid='c',offset=0,data=base64.b64encode(zipped[:10]).decode()))+'\n').encode());self.assertEqual(json.loads(f.readline())['offset'],10)
        f.close();s.close();time.sleep(.05)
        self.assertEqual(self.getjson('/api/status')['dbc']['hash'],digest)
        corrupted=zipped[:-8]+b'\0'*8
        self.assertEqual(self.http('POST','/api/dbc',corrupted,{'X-DBC-Hash':digest,'X-DBC-Size':str(len(DBC))})[0],400)
        self.assertEqual(self.http('POST','/api/dbc',zipped,{'X-DBC-Hash':'0'*64,'X-DBC-Size':str(len(DBC))})[0],400)
        code,data,_=self.http('GET','/api/dbc');self.assertEqual(code,200);self.assertEqual(data,zipped)
        self.stop();self.start();self.assertEqual(self.getjson('/api/status')['dbc']['hash'],digest)
    def test_presets_atomic_restart_and_periodic_stop(self):
        models=[dict(name='Button',bus='Chargeur CD',id=688,extended=False,dlc=4,data='10000000')]
        self.assertEqual(self.http('POST','/api/presets',models)[0],200)
        persisted=json.loads((Path(self.tmp.name)/'presets.json').read_text(encoding='utf-8'))
        self.assertEqual(persisted.get('version') if isinstance(persisted,dict) else None,1)
        self.assertEqual(self.http('POST','/api/presets',[dict(name='bad')])[0],400)
        self.assertEqual(self.getjson('/api/presets'),models)
        self.assertEqual(self.http('POST','/api/replay',dict(index=0,period_ms=20))[0],200)
        time.sleep(.09);self.assertGreater(int(self.getjson('/api/status')['latest']),1)
        self.http('POST','/api/replay',dict(stop=True));n=self.getjson('/api/status')['latest'];time.sleep(.06);self.assertEqual(self.getjson('/api/status')['latest'],n)
        self.stop();self.start();self.assertEqual(self.getjson('/api/presets'),models);self.assertFalse(self.getjson('/api/status')['periodic'])
    def test_play_pause_restart_and_storage_failure(self):
        models=[dict(name='A',bus='Confort',id=42,extended=False,dlc=2,data='11A5'),
                dict(name='B',bus='Confort',id=42,extended=False,dlc=2,data='EEC7'),
                dict(name='CD',bus='Chargeur CD',id=42,extended=True,dlc=1,data='88')]
        self.assertEqual(self.http('POST','/api/presets',models)[0],200)
        for index,bits in [(0,list(range(8))),(1,list(range(8,16)))]:
            self.assertEqual(self.http('POST','/api/replay',dict(index=index,period_ms=40,signal_bits=bits))[0],200)
        self.assertEqual(self.http('POST','/api/replay',dict(index=2,period_ms=60))[0],200)
        self.assertEqual(self.http('POST','/api/replay',dict(index=1,paused=True))[0],200)
        expected=self.getjson('/api/status')['replays']
        saved=Path(self.tmp.name)/'presets.json'
        snapshot=saved.read_bytes();time.sleep(.12)
        self.assertEqual(saved.read_bytes(),snapshot,'periodic emissions must not write flash')
        blocker=Path(self.tmp.name)/'presets.json.tmp';blocker.mkdir()
        try:
            self.assertEqual(self.http('POST','/api/replay',dict(stop=True))[0],500)
            self.assertEqual(self.getjson('/api/status')['replays'],expected,'failed save keeps live replays')
            self.assertEqual(saved.read_bytes(),snapshot,'failed save keeps disk state')
        finally:
            blocker.rmdir()
        self.stop();self.start()
        status=self.getjson('/api/status')
        self.assertEqual(status['replays'],expected)
        self.assertEqual(status['periodic_groups'],2)
        time.sleep(.09)
        frames=self.getjson('/api/frames?after=0&limit=200')['frames']
        self.assertEqual({(f['bus'],f['extended'],f['data']) for f in frames},
                         {('Confort',False,'11C7'),('Chargeur CD',True,'88')})
        self.assertEqual(self.http('POST','/api/replay',dict(stop=True))[0],200)
        self.stop();self.start();self.assertEqual(self.getjson('/api/status')['replays'],[])

    def test_failed_reset_save_does_not_emit_zero(self):
        models=[dict(name='A',bus='Confort',id=42,extended=False,dlc=2,data='11A5')]
        self.assertEqual(self.http('POST','/api/presets',models)[0],200)
        self.assertEqual(self.http('POST','/api/replay',dict(index=0,period_ms=60000))[0],200)
        self.assertEqual(self.http('POST','/api/replay',dict(index=0,paused=True))[0],200)
        before=self.getjson('/api/status')
        (Path(self.tmp.name)/'presets.json.tmp').mkdir()
        self.assertEqual(self.http('POST','/api/replay',dict(index=0,reset=True,data='0000'))[0],500)
        after=self.getjson('/api/status')
        self.assertEqual(after['latest'],before['latest'],'failed reset must not emit a CAN frame')
        self.assertEqual(after['replays'],before['replays'])

    def test_invalid_replay_state_starts_nothing_and_legacy_loads(self):
        models=[dict(name='A',bus='Confort',id=42,extended=False,dlc=1,data='11')]
        self.assertEqual(self.http('POST','/api/presets',models)[0],200)
        self.assertEqual(self.http('POST','/api/replay',dict(index=0,period_ms=40))[0],200)
        self.stop()
        saved=Path(self.tmp.name)/'presets.json'
        config=json.loads(saved.read_text())
        config['replay_state'].append(config['replay_state'][0])
        saved.write_text(json.dumps(config))
        snapshot=saved.read_bytes()
        self.start();status=self.getjson('/api/status')
        self.assertEqual(status['replays'],[])
        self.assertTrue(status['storage_error'])
        self.assertEqual(self.getjson('/api/presets'),models)
        self.assertEqual(saved.read_bytes(),snapshot,'invalid config must not be rewritten')
        self.stop();saved.write_text(json.dumps(dict(version=1,presets=models)))
        self.start();status=self.getjson('/api/status')
        self.assertEqual(status['replays'],[])
        self.assertEqual(status['storage_error'],'')
        self.assertEqual(self.getjson('/api/presets'),models)

    def test_fragmentation_invalid_frames_and_oversize(self):
        s,f,h=self.connect()
        while json.loads(f.readline())['type']!='ready':pass
        f.write(b'{"type":"pi');f.write(b'ng","rid":"p"}\n')
        self.assertEqual(json.loads(f.readline())['type'],'pong')
        f.write(b'x'*2100+b'\n{"type":"ping","rid":"p2"}\n')
        msg=json.loads(f.readline())
        if msg['type']=='error':msg=json.loads(f.readline())
        self.assertEqual(msg['type'],'pong')
        self.assertEqual(self.http('POST','/api/keys',dict(value=True))[0],400)
        f.close();s.close()
    def test_failed_storage_does_not_replace_active_presets(self):
        original=self.getjson('/api/presets')
        (Path(self.tmp.name)/'presets.json.tmp').mkdir()
        model=[dict(name='valid',bus='Confort',id=1,extended=False,dlc=0,data='')]
        self.assertEqual(self.http('POST','/api/presets',model)[0],500)
        self.assertEqual(self.getjson('/api/presets'),original)
    def test_failed_manifest_same_content_different_gzip_preserves_old_archive(self):
        zipped=gzip.compress(DBC,mtime=1);digest=hashlib.sha256(DBC).hexdigest()
        headers={'X-DBC-Hash':digest,'X-DBC-Size':str(len(DBC))}
        self.assertEqual(self.http('POST','/api/dbc',zipped,headers)[0],200)
        (Path(self.tmp.name)/'dbc.json.tmp').mkdir()
        out=io.BytesIO()
        with gzip.GzipFile(filename='long-name.dbc',fileobj=out,mode='wb',mtime=2) as f:f.write(DBC)
        different=out.getvalue();self.assertNotEqual(len(zipped),len(different))
        self.assertNotEqual(self.http('POST','/api/dbc',different,headers)[0],200)
        self.assertEqual(self.http('GET','/api/dbc')[1],zipped)
        self.stop();self.start();self.assertEqual(self.getjson('/api/status')['dbc']['hash'],digest)
    def test_unknown_storage_version_is_reported_without_rewrite(self):
        self.stop()
        unknown='{"version":99,"presets":[]}'
        (Path(self.tmp.name)/'presets.json').write_text(unknown,encoding='utf-8')
        self.start();self.assertTrue(self.getjson('/api/status')['storage_error'])
        self.assertEqual((Path(self.tmp.name)/'presets.json').read_text(encoding='utf-8'),unknown)

    def test_periodic_signals_merge_on_source_and_keep_other_ids(self):
        a=dict(name='A',bus='Confort',id=42,extended=False,dlc=2,data='11A5',signal='A',dbc_hash='a'*64)
        b=dict(a,name='B',data='EEC7',signal='B')
        other=dict(name='Other',bus='Confort',id=43,extended=False,dlc=1,data='99')
        self.assertEqual(self.http('POST','/api/presets',[a,b,other])[0],200)
        for index,bits in [(0,list(range(8))),(1,list(range(8,16)))]:
            self.assertEqual(self.http('POST','/api/replay',dict(index=index,period_ms=40,signal_bits=bits))[0],200)
        self.assertEqual(self.http('POST','/api/replay',dict(index=2,period_ms=40))[0],200)
        self.assertEqual(self.getjson('/api/status')['periodic_groups'],2)
        self.assertEqual(len(self.getjson('/api/status')['replays']),3)
        after=self.getjson('/api/status')['latest'];time.sleep(.18)
        frames=self.getjson('/api/frames?after='+after+'&limit=8')['frames']
        self.assertGreaterEqual(len(frames),4)
        self.assertEqual({(f['id'],f['data']) for f in frames},{(42,'11C7'),(43,'99')})
        self.assertEqual(self.http('POST','/api/replay',dict(index=0,paused=True))[0],200)
        self.assertEqual(self.http('POST','/api/replay',dict(index=1,paused=True))[0],200)
        self.assertEqual(self.getjson('/api/status')['periodic_groups'],1)
        after=self.getjson('/api/status')['latest'];time.sleep(.12)
        remaining=self.getjson('/api/frames?after='+after+'&limit=8')['frames']
        self.assertTrue(remaining and all(f['id']==43 for f in remaining))
        self.assertEqual(self.http('POST','/api/replay',dict(index=0,paused=False))[0],200)
        self.assertEqual(self.getjson('/api/status')['periodic_groups'],2)
        self.assertEqual(self.http('POST','/api/replay',dict(stop=True))[0],200)
        last=self.getjson('/api/status')['latest'];time.sleep(.06)
        self.assertEqual(self.getjson('/api/status')['latest'],last)

    def test_controlled_periodic_random_runs_on_source_and_stops(self):
        preset=dict(name='controlled',bus='Confort',id=42,extended=False,dlc=2,data='64A5',signal='Wanted',dbc_hash='a'*64)
        self.assertEqual(self.http('POST','/api/presets',[preset])[0],200)
        bounds=dict(bits=list(range(8)),signed=False,min='90',max='110')
        self.assertEqual(self.http('POST','/api/replay',dict(index=0,period_ms=20,variations=[bounds]))[0],200)
        time.sleep(.25)
        self.assertTrue(self.getjson('/api/status')['periodic_random'])
        frames=self.getjson('/api/frames?after=0&limit=8')['frames']
        self.assertGreaterEqual(len(frames),3)
        values=[int(f['data'][:2],16) for f in frames]
        self.assertTrue(all(90<=v<=110 for v in values))
        self.assertGreater(len(set(values)),1)
        self.assertTrue(all(f['data'][2:]=='A5' for f in frames))
        self.assertEqual(self.http('POST','/api/replay',dict(stop=True))[0],200)
        last=self.getjson('/api/status')['latest'];time.sleep(.07)
        self.assertEqual(self.getjson('/api/status')['latest'],last)
        self.stop();self.start()
        self.assertFalse(self.getjson('/api/status')['periodic'])
        self.assertEqual(self.getjson('/api/presets')[0]['data'],'64A5')
        self.assertEqual(self.getjson('/api/presets')[0]['signal'],'Wanted')
        self.assertEqual(self.getjson('/api/presets')[0]['dbc_hash'],'a'*64)

if __name__=='__main__':unittest.main(verbosity=2)
