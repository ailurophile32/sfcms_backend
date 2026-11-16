// 仅在临时内存PostgreSQL中执行；不接受目标库连接，避免误执行真实库迁移。
// 运行：node sql/tests/test_supplier_business_separation.mjs <PGlite模块路径> [JSON报告路径] [只读导出的dev夹具JSON]
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import assert from 'node:assert/strict';

if (!process.argv[2]) throw new Error('请提供隔离测试依赖@electric-sql/pglite/dist/index.js的本地路径');
const { PGlite } = await import(pathToFileURL(path.resolve(process.argv[2])).href);
const sqlDirectory = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const schema = fs.readFileSync(path.join(sqlDirectory, 'sfjz_business_reset_pg18_20261106.sql'), 'utf8').replaceAll('\r\n', '\n');
const migration = fs.readFileSync(path.join(sqlDirectory, 'sfjz_supplier_business_separation_pg_20261115.sql'), 'utf8');
const rename = fs.readFileSync(path.join(sqlDirectory, 'sfjz_supplier_config_names_pg_20261116.sql'), 'utf8');
const renameRollback = rename.replace("v_mode constant text := 'upgrade'", "v_mode constant text := 'rollback'");
const results = [];
const db = new PGlite();
const scalar = async (sql, parameters = []) => Object.values((await db.query(sql, parameters)).rows[0])[0];
async function seed(table, values) {
  const columns = (await db.query("select column_name,data_type from information_schema.columns where table_schema='public' and table_name=$1 and is_nullable='NO' and column_default is null", [table])).rows;
  const row = { ...values };
  for (const { column_name: name, data_type: type } of columns) {
    if (name in row) continue;
    row[name] = /int|numeric/.test(type) ? 0 : type === 'boolean' ? false : type.includes('timestamp') ? '2026-11-15' : type === 'jsonb' ? '{}' : '';
  }
  await db.query(`insert into public.${table} (${Object.keys(row).map(k => `"${k}"`).join(',')}) values (${Object.keys(row).map((_,i) => '$'+(i+1)).join(',')})`, Object.values(row));
}
async function setup() {
  await db.exec('drop schema public cascade; create schema public;');
  for (const table of ['sf_nuclear_quality_plan', 'sf_supplier_witness_plan', 'sf_witness_notice', 'sys_workflow_instance', 'sys_workflow_config', 'sys_workflow_config_snapshot', 'sf_dict_ref', 'sf_dict_type']) {
    const match = schema.match(new RegExp(`CREATE TABLE public\\.${table} \\(.*?\\n\\);`, 's'));
    assert(match, table);
    await db.exec(match[0].replaceAll('COLLATE public.sfjz_ai_ci', 'COLLATE "C"'));
  }
  // 系统基础表不在业务重置SQL内，按当前字段契约搭建测试夹具。
  await db.exec(`create table sys_menu (menu_id bigint primary key,menu_name varchar(100) not null,parent_id bigint default 0,
    order_num int default 0,path varchar(255) default '',component varchar(255) default '',route_name varchar(100) default '',query varchar(255) default '',
    is_frame smallint default 1,is_cache smallint default 0,menu_type char(1),visible smallint default 0,status smallint default 0,
    del_flag varchar(20) default '0',perms varchar(150),icon varchar(100) default '',create_by varchar(64),create_time timestamp,
    update_by varchar(64),update_time timestamp,remark varchar(1000));
    create table sys_role_menu (role_id bigint,menu_id bigint,primary key(role_id,menu_id));
    create table sys_form_code (rule_id bigint primary key,rule_code varchar(32),rule_name varchar(100),form_type smallint,template varchar(255),
      prefix varchar(100) default '',seq_length int default 4,start_seq bigint default 1,current_seq bigint default 1,reset_cycle varchar(20) default 'year',
      current_period varchar(100),status smallint default 0,del_flag varchar(20) default '0',create_by varchar(64),create_time timestamp,
      update_by varchar(64),update_time timestamp,remark varchar(1000));
    alter table sf_dict_ref add primary key(dict_id,menu_id);`);
  for (const [id, name, module, order] of [[153,'核电质量计划','nuclearQualityPlan',1],[157,'见证通知单','witnessNotice',2],[159,'供方见证计划','supplierWitnessPlan',3]]) {
    await seed('sys_menu', {menu_id:id,menu_name:name,parent_id:100,order_num:order,path:module,component:`planManagement/${module}/index`,menu_type:'C',perms:`planManagement:${module}:list`});
    await seed('sys_role_menu', {role_id:2,menu_id:id});
  }
  let id = 200;
  for (const [module, parent, actions] of [['nuclearQualityPlan',153,['query','add','edit','remove','import','export','copy']],['witnessNotice',157,['query','add','edit','remove','export','copy','print']],['supplierWitnessPlan',159,['add','notice']]])
    for (const action of actions) {
      await seed('sys_menu', {menu_id:id,menu_name:action,parent_id:parent,menu_type:'F',perms:`planManagement:${module}:${action}`});
      await seed('sys_role_menu', {role_id:2,menu_id:id++});
    }
  await seed('sys_role_menu', {role_id:7,menu_id:157});
  await db.exec("insert into sys_role_menu select 8,menu_id from sys_menu where perms='planManagement:witnessNotice:print'");
  const config = '{"nodes":[{"nodeCode":"ENTRY","name":"录入","type":0,"actions":["submit"]}]}';
  await seed('sys_workflow_config', {config_id:1,flow_code:'WITNESS_NOTICE',flow_name:'见证通知单',form_type:157,form_key:4,version:'26.11.1',status:0,config_json:config});
  await seed('sys_workflow_config_snapshot',{snapshot_id:1,config_id:1,flow_code:'WITNESS_NOTICE',flow_name:'见证通知单',form_type:157,form_key:4,version:'26.11.1',config_snapshot:config});
  await seed('sys_form_code',{rule_id:1,rule_code:'WITNESS_NOTICE',rule_name:'通知编号',form_type:4,template:'TZ-{YYYY}-{SEQ}',current_seq:5});
}
const granted = async (role, permission) => scalar('select exists(select 1 from sys_role_menu r join sys_menu m on m.menu_id=r.menu_id where r.role_id=$1 and m.perms=$2)', [role,permission]);
async function verifyMigration() {
  const oldPerm = await scalar('select perms from sys_menu where menu_id=157');
  const oldFlow = await scalar('select to_jsonb(c) from sys_workflow_config c where form_key=4');
  const oldMaxMenuId = await scalar('select max(menu_id) from sys_menu');
  const originalRoles = (await db.query('select role_id,menu_id from sys_role_menu where menu_id<=$1 order by role_id,menu_id',[oldMaxMenuId])).rows;
  await db.exec(migration);
  assert.equal(await scalar('select perms from sys_menu where menu_id=157'), oldPerm);
  assert.deepEqual(await scalar('select to_jsonb(c) from sys_workflow_config c where form_key=4'), oldFlow);
  assert.deepEqual((await db.query('select role_id,menu_id from sys_role_menu where menu_id<=$1 order by role_id,menu_id',[oldMaxMenuId])).rows,originalRoles);
  assert.equal(await granted(7,'planManagement:supplierWitnessNotice:list'), true);
  assert.equal(await granted(7,'planManagement:supplierWitnessNotice:edit'), false);
  assert.equal(await granted(8,'planManagement:supplierWitnessNotice:print'), true);
  assert.equal(await granted(8,'planManagement:supplierWitnessNotice:edit'), false);
  const pages = (await db.query("select menu_name,order_num from sys_menu where menu_id=159 or perms in ('planManagement:supplierNuclearQualityPlan:list','planManagement:supplierWitnessNotice:list') order by order_num")).rows;
  assert.deepEqual(pages.map(p=>p.menu_name),['供方核电质量计划','供方见证计划','供方见证通知单']);
  assert.equal(pages[1].order_num,pages[0].order_num+1); assert.equal(pages[2].order_num,pages[1].order_num+1);
  assert.equal(await scalar('select flow_code from sys_workflow_config where form_key=8'), 'WF_GFJZTZD');
  assert.equal(await scalar('select flow_code from sys_workflow_config_snapshot where form_key=8'), 'WF_GFJZTZD');
  assert.equal(await scalar('select rule_code from sys_form_code where form_type=8'), 'GFJZTZ_CODE');
  const count = await scalar('select count(*) from sys_role_menu');
  await db.exec(migration);
  assert.equal(await scalar('select count(*) from sys_role_menu'),count);
}
async function test(name, run) { await setup(); await run(); results.push({name,passed:true}); console.log('PASS',name); }
const rollback = migration.replace("v_mode constant text := 'upgrade'", "v_mode constant text := 'rollback'");
try {
  await test('已有配置改名、原编码编号不变、历史快照不变、幂等及精确回滚', async () => {
    await db.exec(migration);
    await seed('sys_workflow_config', {config_id:3,flow_code:'WF_NUCLEAR',flow_name:'核电质量计划',form_type:153,form_key:0,version:'26.11.1',status:0,config_json:'{}'});
    await seed('sys_form_code', {rule_id:3,rule_code:'NUCLEAR_CODE',rule_name:'核电质量计划编号',form_type:0,template:'HD-{SEQ}',current_seq:23});
    await db.exec("update sys_workflow_config set flow_code='SUPPLIER_WITNESS_NOTICE' where form_key=8; update sys_workflow_config_snapshot set flow_code='SUPPLIER_WITNESS_NOTICE' where form_key=8; update sys_form_code set rule_code='SUPPLIER_WITNESS_NOTICE',current_seq=19 where form_type=8");
    const ids = {sys_workflow_config:'config_id',sys_form_code:'rule_id',sys_menu:'menu_id',sys_workflow_config_snapshot:'snapshot_id'};
    const rows = async table => (await db.query(`select to_jsonb(t) as row from ${table} t order by ${ids[table]}`)).rows.map(r=>r.row);
    const beforeFlows = await rows('sys_workflow_config');
    const beforeRules = await rows('sys_form_code');
    const beforeMenus = await rows('sys_menu');
    const beforeSnapshots = await rows('sys_workflow_config_snapshot');
    await db.exec(rename);
    assert.deepEqual(await rows('sys_workflow_config'), beforeFlows.map(r=>({...r,
      flow_code:r.form_key===8?'WF_GFJZTZD':r.flow_code,
      flow_name:r.form_key===0?'厂内核电质量计划':r.form_key===4?'厂内见证通知单':r.flow_name})));
    assert.deepEqual(await rows('sys_form_code'), beforeRules.map(r=>({...r,
      rule_code:r.form_type===8?'GFJZTZ_CODE':r.rule_code,
      rule_name:r.form_type===0?'厂内核电质量计划编号':r.form_type===4?'厂内见证通知单编号':r.rule_name})));
    assert.equal(await scalar('select menu_name from sys_menu where menu_id=153'),'厂内核电质量计划');
    assert.equal(await scalar('select menu_name from sys_menu where menu_id=157'),'厂内见证通知单');
    assert.deepEqual(await rows('sys_workflow_config_snapshot'), beforeSnapshots);
    await db.exec(rename);
    // 运行中的独立编号流水可以继续增加，回滚只恢复编码和名称。
    await db.exec('update sys_form_code set current_seq=current_seq+1 where form_type=8');
    await db.exec(renameRollback);
    assert.deepEqual(await rows('sys_workflow_config'), beforeFlows);
    assert.deepEqual(await rows('sys_form_code'), beforeRules.map(r=>({...r,current_seq:r.current_seq+(r.form_type===8?1:0)})));
    assert.deepEqual(await rows('sys_menu'), beforeMenus);
    assert.deepEqual(await rows('sys_workflow_config_snapshot'), beforeSnapshots);
    assert.equal(await scalar('select count(*)::int from sf_supplier_config_names_backup_20261116'),0);
  });
  for (const [table,mutation,message] of [
    ['流程',"update sys_workflow_config set flow_code='SUPPLIER_WITNESS_NOTICE' where form_key=8; insert into sys_workflow_config select (jsonb_populate_record(null::sys_workflow_config,to_jsonb(c)||'{\"config_id\":9,\"form_key\":1,\"flow_code\":\"WF_GFJZTZD\"}'::jsonb)).* from sys_workflow_config c where form_key=4",'WF_GFJZTZD 已被其它业务占用'],
    ['编号',"update sys_form_code set rule_code='SUPPLIER_WITNESS_NOTICE' where form_type=8; insert into sys_form_code(rule_id,rule_code,rule_name,form_type,template) values(9,'GFJZTZ_CODE','冲突',1,'X-{SEQ}')",'GFJZTZ_CODE 已被其它业务占用'],
  ]) await test(`增量改名拒绝${table}编码冲突并整体回滚`,async()=>{
    await db.exec(migration); await db.exec(mutation);
    await assert.rejects(()=>db.exec(rename),e=>e.message.includes(message));
    assert.equal(await scalar('select flow_name from sys_workflow_config where form_key=4'),'见证通知单');
    assert.equal(await scalar("select to_regclass('public.sf_supplier_config_names_backup_20261116')"),null);
  });
  await test('管理员修改名称后拒绝覆盖或回滚',async()=>{
    await db.exec(migration); await db.exec(rename);
    await db.exec("update sys_workflow_config set flow_name='管理员新名称' where form_key=4");
    await assert.rejects(()=>db.exec(rename),e=>e.message.includes('已被修改或删除'));
    await assert.rejects(()=>db.exec(renameRollback),e=>e.message.includes('已被修改或删除'));
    assert.equal(await scalar('select flow_name from sys_workflow_config where form_key=4'),'管理员新名称');
    assert.equal(await scalar('select rule_name from sys_form_code where form_type=4'),'厂内见证通知单编号');
  });
  await test('标准菜单升级、权限隔离、重复执行及回滚', async () => {
    await verifyMigration(); await db.exec(rollback);
    assert.equal(await scalar("select count(*)::int from sys_menu where perms='planManagement:supplierWitnessNotice:list'"),0);
  });
  for (const permission of [null,'','legacy:witness:list']) await test(`原通知菜单旧权限${String(permission)}`,async()=>{
    await db.query('update sys_menu set perms=$1 where menu_id=157',[permission]); await verifyMigration();
  });
  await test('原通知菜单直接使用query且没有查询子按钮',async()=>{
    await db.exec("update sys_menu set perms='planManagement:witnessNotice:query' where menu_id=157; delete from sys_menu where parent_id=157 and perms='planManagement:witnessNotice:query'");
    await verifyMigration(); assert.equal(await granted(7,'planManagement:supplierWitnessNotice:query'),true);
  });
  await test('三个原菜单组件兼容大小写及反斜杠',async()=>{
    await db.exec("update sys_menu set perms='',component=upper(replace(component,'/',chr(92))) where menu_type='C'"); await verifyMigration();
  });
  await test('业务组件冲突时拒绝猜测原菜单',async()=>{
    await db.exec("insert into sys_menu select (jsonb_populate_record(null::sys_menu,to_jsonb(m)||'{\"menu_id\":999}'::jsonb)).* from sys_menu m where menu_id=157");
    await assert.rejects(()=>db.exec(migration),e=>e.message.includes('读取厂内见证通知单菜单')&&e.message.includes('P0003'));
  });
  await test('新供方通知阻止回滚',async()=>{
    await db.exec(migration); await seed('sf_witness_notice',{notice_id:1,notice_no:'GF-TEST',category_type:1,version:0});
    await assert.rejects(()=>db.exec(rollback),e=>e.message.includes('已产生供方新增业务'));
  });
  for (const [name,mutation,message] of [
    ['原流程绑定错误菜单',"update sys_workflow_config set form_type=153",'菜单绑定'],
    ['原快照属于错误表单',"update sys_workflow_config_snapshot set form_key=1",'表单或菜单绑定不一致'],
    ['原快照没有流程节点',"update sys_workflow_config_snapshot set config_snapshot='{\"nodes\":[]}'",'没有流程节点'],
    ['原快照节点格式错误',"update sys_workflow_config_snapshot set config_snapshot='{\"nodes\":{}}'",'有效nodes数组'],
    ['原快照不是有效JSON',"update sys_workflow_config_snapshot set config_snapshot='INVALID'",'已发布快照'],
    ['原编号没有流水号',"update sys_form_code set template='FIXED-CODE'",'流水号占位符'],
    ['新流程编码已被占用',"insert into sys_workflow_config select (jsonb_populate_record(null::sys_workflow_config,to_jsonb(c)||'{\"config_id\":2,\"form_key\":1,\"flow_code\":\"WF_GFJZTZD\"}'::jsonb)).* from sys_workflow_config c",'流程编码已被其它业务占用'],
    ['新编号编码已被占用',"insert into sys_form_code(rule_id,rule_code,rule_name,form_type,template) values(2,'GFJZTZ_CODE','冲突',1,'X-{SEQ}')",'规则编码已被其它业务占用'],
  ]) await test(name,async()=>{
    await db.exec(mutation); await assert.rejects(()=>db.exec(migration),e=>e.message.includes(message));
    assert.equal(await scalar("select to_regclass('public.sf_supplier_separation_backup_20261115')"),null);
  });
  for (const [name, mutation, step] of [
    ['厂内质量菜单',"delete from sys_menu where menu_id=153",'读取厂内核电质量计划菜单'],
    ['厂内通知菜单',"delete from sys_menu where menu_id=157",'读取厂内见证通知单菜单'],
    ['供方计划菜单',"delete from sys_menu where menu_id=159",'读取供方见证计划菜单'],
    ['原启用流程',"update sys_workflow_config set status=1",'读取原启用的见证通知流程'],
    ['原发布快照',"delete from sys_workflow_config_snapshot",'已发布快照（config_id=1）'],
    ['原启用编号',"update sys_form_code set status=1",'读取原启用的见证通知编号规则'],
  ]) await test('真正缺失'+name,async()=>{
    await db.exec(mutation); await assert.rejects(()=>db.exec(migration),e=>e.message.includes(step)&&e.message.includes('P0002'));
    assert.equal(await scalar("select to_regclass('public.sf_supplier_separation_backup_20261115')"),null);
    assert.equal(await scalar("select count(*)::int from information_schema.columns where table_name='sf_nuclear_quality_plan' and column_name='plan_scope'"),0);
  });
  if (process.argv[4]) {
    const fixture = JSON.parse(fs.readFileSync(process.argv[4],'utf8'));
    assert.equal(fixture.identity.database,'sfjzcms_dev');
    assert.equal(fixture.identity.read_only,'on');
    await db.exec('drop schema public cascade; create schema public;');
    const tableNames = [...new Set(fixture.columns.map(c=>c.table_name))];
    for (const table of tableNames) {
      const definitions = fixture.columns.filter(c=>c.table_name===table).map(c=>`"${c.column_name}" ${c.type}`+
        (c.collation?' COLLATE "C"':'')+(c.identity==='d'?' GENERATED BY DEFAULT AS IDENTITY':c.default_expression?` DEFAULT ${c.default_expression}`:'')+(c.not_null?' NOT NULL':''));
      await db.exec(`create table public."${table}" (${definitions.join(',')})`);
    }
    const constraintIndexes = new Set();
    for (const c of fixture.constraints.filter(c=>['c','p','u'].includes(c.contype))) {
      await db.exec(`alter table public."${c.table_name}" add constraint "${c.conname}" ${c.definition.replaceAll('COLLATE public.sfjz_ai_ci','COLLATE "C"')}`);
      constraintIndexes.add(c.conname);
    }
    for (const index of fixture.indexes.filter(i=>!constraintIndexes.has(i.indexname)))
      await db.exec(index.indexdef.replaceAll('COLLATE public.sfjz_ai_ci','COLLATE "C"'));
    const insertRows = async (table,rows)=>{
      for (const row of rows) {
        const entries = Object.entries(row).map(([k,v])=>[k,typeof v==='object'&&v!==null?JSON.stringify(v):v]);
        await db.query(`insert into public."${table}" (${entries.map(([k])=>`"${k}"`).join(',')}) values (${entries.map((_,i)=>'$'+(i+1)).join(',')})`,entries.map(([,v])=>v));
      }
    };
    for (const [table,rows] of [['sys_menu',fixture.menus],['sys_role_menu',fixture.roles],['sys_workflow_config',fixture.configs],['sys_workflow_config_snapshot',fixture.snapshots],['sys_form_code',fixture.rules],['sf_dict_type',fixture.dictionaries],['sf_dict_ref',fixture.dictionary_refs]]) await insertRows(table,rows);
    for (const c of fixture.columns.filter(c=>c.identity==='d')) {
      const sequence = await scalar('select pg_get_serial_sequence($1,$2)',['public.'+c.table_name,c.column_name]);
      const original = fixture.sequences.find(s=>s.sequencename===sequence.split('.').at(-1));
      await db.query(`select setval($1,greatest(coalesce((select max("${c.column_name}") from public."${c.table_name}"),1),$2),true)`,[sequence,original?.last_value||1]);
    }
    await db.exec('create table sys_user (user_id bigint,user_name varchar(100),nick_name varchar(100),del_flag varchar(20))');
    await insertRows('sys_user',fixture.audit_user);
    for (const f of fixture.functions) await db.exec(f.definition);
    for (const trigger of fixture.triggers) await db.exec(trigger.definition);
    const sourceConfig = fixture.configs.find(c=>c.form_key===4 && String(c.status)==='0' && c.del_flag==='0');
    const sourceRule = fixture.rules.find(r=>r.form_type===4 && String(r.status)==='0' && r.del_flag==='0');
    assert(sourceConfig); assert(sourceRule);
    const sourceSnapshot = fixture.snapshots.filter(s=>s.config_id===sourceConfig.config_id).at(-1);
    const original = await scalar('select to_jsonb(c) from sys_workflow_config c where config_id=$1',[sourceConfig.config_id]);
    const originalRule = await scalar('select to_jsonb(r) from sys_form_code r where rule_id=$1',[sourceRule.rule_id]);
    await db.exec(migration);
    const cloned = (await db.query('select c.*,s.config_snapshot from sys_workflow_config c join sys_workflow_config_snapshot s on s.config_id=c.config_id where c.form_key=8')).rows;
    assert.equal(cloned.length,1); assert.deepEqual(JSON.parse(cloned[0].config_snapshot),JSON.parse(sourceSnapshot.config_snapshot));
    const targetMenu = await scalar("select menu_id from sys_menu where perms='planManagement:supplierWitnessNotice:list'");
    assert.equal(cloned[0].form_type,targetMenu);
    assert.equal(await scalar('select template from sys_form_code where form_type=8'),'GF-'+sourceRule.template);
    assert.equal(await scalar('select current_seq from sys_form_code where form_type=8'),sourceRule.start_seq);
    assert.deepEqual(await scalar('select to_jsonb(r) from sys_form_code r where rule_id=$1',[sourceRule.rule_id]),originalRule);
    assert.deepEqual(await scalar('select to_jsonb(c) from sys_workflow_config c where config_id=$1',[sourceConfig.config_id]),original);
    let checkedRoleGrants = 0;
    for (const [sourceId,module] of [[fixture.lookups.v_old_quality[0].menu_id,'supplierNuclearQualityPlan'],[fixture.lookups.v_old_notice[0].menu_id,'supplierWitnessNotice']]) {
      const eligible = fixture.menus.filter(m=>m.del_flag==='0' && (m.menu_id===sourceId || m.parent_id===sourceId && m.menu_type==='F'
        && (module==='supplierWitnessNotice' || ['query','add','edit','remove','import','export','copy'].includes(m.perms?.split(':')[2]))));
      for (const menu of eligible) for (const role of fixture.roles.filter(r=>r.menu_id===menu.menu_id)) {
        const action = menu.menu_id===sourceId?'list':menu.perms.split(':')[2];
        assert.equal(await granted(role.role_id,`planManagement:${module}:${action}`),true); checkedRoleGrants++;
        assert.equal(await scalar('select exists(select 1 from sys_role_menu where role_id=$1 and menu_id=$2)',[role.role_id,menu.menu_id]),true);
      }
    }
    const counts = await scalar('select count(*) from sys_role_menu'); await db.exec(migration);
    assert.equal(await scalar('select count(*) from sys_role_menu'),counts);
    await db.exec(rollback);
    assert.equal(await scalar("select count(*)::int from sys_menu where perms='planManagement:supplierWitnessNotice:list'"),0);
    results.push({name:'dev实际字段、约束、索引、审计触发器及配置的影子升级、重复执行和回滚',checkedRoleGrants,passed:true});
    console.log('PASS',results.at(-1).name);
  }
} finally {
  await db.close();
  const report = {engine:'PGlite/PostgreSQL WASM',realUserDatabaseExecuted:false,results};
  if (process.argv[3]) fs.writeFileSync(process.argv[3],JSON.stringify(report,null,2));
}
