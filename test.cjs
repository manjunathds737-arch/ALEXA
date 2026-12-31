const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict')
const src=fs.readFileSync(__dirname+'/app/src/main/assets/index.html','utf8').split('<script>')[1].split('</script>')[0]
const localStorage={},calls=[],requests=[]
let allow=false
function launch(){
 const nodes={}
 const node=id=>nodes[id]??={append(){},insertAdjacentHTML(){},querySelector:()=>node('child'),getContext:()=>new Proxy({createRadialGradient:()=>({addColorStop(){}})},{get:(o,k)=>o[k]||(()=>{})})}
 const env={localStorage,document:{getElementById:node,querySelector:node,createElement:node},Phone:{action:(...a)=>calls.push(a)},cancelAnimationFrame(){},matchMedia:()=>({matches:true}),setTimeout,clearTimeout,AbortController,confirm:()=>allow,fetch:async(url,opts)=>{requests.push(JSON.parse(opts.body));return {ok:true,json:async()=>({candidates:[{content:{parts:[{text:'test response'}]}}]})}}}
 env.window=env
 env.confirm=()=>allow
 const run=s=>vm.runInNewContext(s,env)
 run(src)
 return run
}
async function test(){
 let run=launch()
 run("wake('start')")
 assert.equal(calls.length,0)
 allow=true
 run("wake('start');wake('end')")
 assert.deepEqual(calls.splice(0),[['start',''],['end','']])
 allow=false
 run("heard('open WhatsApp')")
 assert.equal(calls.length,0)
 assert.equal(run("$('query').value"),'open WhatsApp')
 run("command('remember private note');command('add task study')")
 run=launch()
 assert.equal(run("data.notes[0].text"),'private note')
 assert.equal(run("data.tasks[0].text"),'study')
 for(let [q,r] of [['25 × 4','100'],['1/0','Cannot calculate that.'],['calculate 2 + 3','5']]){
 assert.equal(run("command('"+q+"');chat.at(-1)[1]"),r)}
 for(let [q,k,v] of [['set alarm for 6:30 PM','alarm','18:30'],['alarm 12 am','alarm','00:00'],['timer 10 minutes','timer','600'],['open WhatsApp','open','WhatsApp'],['turn off flashlight','torch','off'],['volume up','volume','up']]){
 run("command('"+q+"')");assert.deepEqual(calls.pop(),[k,v])}
 run("command('alarm 28:00')")
 assert.equal(calls.length,0)
 await run("online('offline')")
 await run("key='mock';online('declined')")
 assert.equal(requests.length,0)
 allow=true
 await run("online('approved')")
 assert.deepEqual(requests,[{contents:[{role:'user',parts:[{text:'approved'}]}]}])
 assert.equal(run("chat.at(-1)[1]"),'test response')
 console.log('Passed storage, math, routing and consent tests')
}
test()
