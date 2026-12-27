import {createServer} from 'node:http'
import {DatabaseSync} from 'node:sqlite'
import {randomBytes,createHash,timingSafeEqual,scrypt} from 'node:crypto'
import {promisify} from 'node:util'
import {pathToFileURL} from 'node:url'

const derive=promisify(scrypt)
const random=()=>randomBytes(32).toString('hex')
const digest=s=>createHash('sha256').update(s).digest('hex')
const fail=status=>{throw Object.assign(new Error(),{status})}
async function body(req,max) {
  let size=0
  const parts=[]
  for await(const chunk of req) {
    size+=chunk.length
    if(size>max) fail(413)
    parts.push(chunk)
  }
  return Buffer.concat(parts)
}
export function createService(path) {
  const db=new DatabaseSync(path)
  db.exec(`PRAGMA journal_mode=WAL;
    CREATE TABLE IF NOT EXISTS users(name TEXT PRIMARY KEY,salt TEXT,proof BLOB);
    CREATE TABLE IF NOT EXISTS sessions(key TEXT PRIMARY KEY,name TEXT,expires INTEGER);
    CREATE TABLE IF NOT EXISTS notes(name TEXT,id TEXT,rev INTEGER,data BLOB,PRIMARY KEY(name,id));`)
  const query=(sql)=>db.prepare(sql)
  const limits=new Map()
  let pending=0
  const server=createServer(async(req,res)=>{
    function reply(data={}) {
      res.writeHead(200,{'Content-Type':Buffer.isBuffer(data)?'application/octet-stream':'application/json','Cache-Control':'no-store'})
      res.end(Buffer.isBuffer(data)?data:JSON.stringify(data))
    }
    try {
      const url=new URL(req.url,'http://localhost')
      const route=url.pathname
      if(req.method==='POST' && ['/register','/login'].includes(route)) {
        const ip=req.socket.remoteAddress
        const now=Date.now()
        const hits=(limits.get(ip)||[]).filter(time=>now-time<60000)
        if(hits.length>=30||pending>=4) fail(429)
        limits.set(ip,[...hits,now])
        let account
        try { account=JSON.parse(await body(req,1024)) } catch { fail(400) }
        const {name,secret}=account??{}
        if(typeof name!=='string'||!/^[a-z0-9_.-]{3,40}$/.test(name)||typeof secret!=='string'||!/^[a-f0-9]{64}$/.test(secret)) fail(400)
        const row=query('SELECT * FROM users WHERE name=?').get(name)
        const salt=row?.salt??random()
        let proof
        pending++
        try { proof=await derive(secret,salt,32,{N:32768,r:8,p:2,maxmem:67108864}) }
        finally { pending-- }
        if(route==='/register') {
          if(process.env.SPARK_SIGNUP!=='1') fail(403)
          if(!query('INSERT OR IGNORE INTO users VALUES(?,?,?)').run(name,salt,proof).changes) fail(409)
        } else if(!row||!timingSafeEqual(row.proof,proof)) fail(401)
        const token=random()
        query('DELETE FROM sessions WHERE expires<=?').run(now)
        query('INSERT INTO sessions VALUES(?,?,?)').run(digest(token),name,now+30*86400000)
        return reply({token})
      }
      const key=digest((req.headers.authorization||'').replace(/^Bearer /,''))
      const session=query('SELECT name FROM sessions WHERE key=? AND expires>?').get(key,Date.now())
      if(!session) fail(401)
      const {name}=session
      if(route==='/logout'&&req.method==='POST') {
        query('DELETE FROM sessions WHERE key=?').run(key)
        return reply()
      }
      if(route==='/notes'&&req.method==='GET')
        return reply(query('SELECT id,rev,data IS NULL AS removed FROM notes WHERE name=?').all(name))
      const id=route.match(/^\/notes\/([1-9][0-9]{0,18})$/)?.[1]
      if(!id) fail(404)
      const rev=Number(url.searchParams.get('rev'))
      if(req.method==='GET') {
        const item=query('SELECT data FROM notes WHERE name=? AND id=? AND rev=?').get(name,id,rev)
        if(!item?.data) fail(409)
        return reply(Buffer.from(item.data))
      }
      if(!['PUT','DELETE'].includes(req.method)) fail(405)
      const data=req.method==='PUT'?await body(req,128*1024*1024):null
      if(data&&data.length<32) fail(400)
      const prev=query('SELECT rev FROM notes WHERE name=? AND id=?').get(name,id)
      if((prev?.rev??0)!==rev) fail(409)
      if(data) {
        const {total}=query('SELECT coalesce(sum(length(data)),0) AS total FROM notes WHERE name=? AND id<>?').get(name,id)
        if(total+data.length>2*1024**3) fail(413)
      }
      query('INSERT OR REPLACE INTO notes VALUES(?,?,?,?)').run(name,id,rev+1,data)
      return reply({rev:rev+1})
    } catch(e) {res.writeHead(e.status||500);res.end()}
  })
  server.on('close',()=>db.close())
  return server
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href)
  createService(process.env.SPARK_DB||'spark.sqlite').listen(Number(process.env.PORT||8791),'127.0.0.1')

