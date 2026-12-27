import {test} from 'node:test'
import assert from 'node:assert/strict'
import {createService} from './server.mjs'

test('separate accounts, stale revisions, removal and logout',async t=>{
  process.env.SPARK_SIGNUP='1'
  const server=createService(':memory:')
  await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve))
  t.after(()=>server.close())
  const api=(path,method='GET',token='',body)=>fetch('http://127.0.0.1:'+server.address().port+path,
    {method,headers:{Authorization:'Bearer '+token},body})
  const auth=(name,secret,route='/register')=>api(route,'POST','',JSON.stringify({name,secret:secret.repeat(64)}))
  const a=(await (await auth('alice','a')).json()).token
  const b=(await (await auth('bob','b')).json()).token
  assert.equal((await auth('alice','b')).status,409)
  assert.equal((await auth('alice','c','/login')).status,401)
  assert.equal((await api('/notes')).status,401)
  const path='/notes/123?rev='
  const write=()=>api(path+0,'PUT',a,Buffer.alloc(90,1))
  assert.deepEqual((await Promise.all([write(),write()])).map(r=>r.status).sort(),[200,409])
  assert.equal((await api(path+1,'GET',a)).status,200)
  assert.equal((await api(path+1,'GET',b)).status,409)
  assert.deepEqual(await (await api('/notes','GET',b)).json(),[])
  assert.equal((await api(path+1,'DELETE',a)).status,200)
  assert.deepEqual(await (await api('/notes','GET',a)).json(),[{id:'123',rev:2,removed:1}])
  assert.equal((await api('/logout','POST',a)).status,200)
  assert.equal((await api('/notes','GET',a)).status,401)
})
