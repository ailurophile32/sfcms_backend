/**
 * 用内存 PostgreSQL (PGlite) 执行正式SQL，禁止连接业务数据库。
 * 运行：node sql/tests/witness_notice_merge_config.test.cjs <临时安装@electric-sql/pglite的node_modules目录>
 * 依赖仅安装到独立测试目录，不修改项目依赖；无常驻进程，完成后关闭内存数据库。
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { PGlite } = require(path.resolve(process.argv[2], '@electric-sql/pglite'));
const sqlDir = path.resolve(__dirname, '..');
const forward = fs.readFileSync(path.join(sqlDir, 'sfjz_witness_notice_merge_config_pg_20261126.sql'), 'utf8');
const rollback = fs.readFileSync(path.join(sqlDir, 'sfjz_witness_notice_merge_config_rollback_pg_20261126.sql'), 'utf8');
const verify = fs.readFileSync(path.join(sqlDir, 'sfjz_witness_notice_merge_config_verify_pg_20261126.sql'), 'utf8');
const cases = [];
const test = (name, fn) => cases.push({ name, fn });
const oldConfig = () => {
  const sections = ['notice_entry','cust_attend','int_attend','exec_entry','notice_close'];
  const codes = ['ENTRY','CUSTOMER','INTERNAL','EXEC','CLOSE','DONE'];
  const nodes = codes.map((code, index) => ({
    nodeCode: code, name: ['通知信息','客户出席人员安排','内部出席人员安排','见证执行信息录入','审核关闭','完成'][index],
    type: index === 5 ? 3 : index === 4 ? 1 : 0, signMode: 0,
    operatorStrategy: 3, roleId: 17, role: '制造质控',
    operatorConfigs: { '3': { operatorRules: [{ scopeId: 100, staffIds: [9,10] }] } },
    sectionKeys: index < 5 ? [sections[index]] : [], stage: index,
    actions: index === 5 ? [] : ['submit','withdraw','transfer','communicate','reject'],
    deadlineDays: index === 2 ? 3 : 5, ccEnabled: false, ccTiming: '', ccTargetIds: [],
    rollbackRule: index > 0 && index < 5 ? { range: 'previous', resubmitMode: 'normal' } : undefined,
  }));
  nodes[1].submitButtonText = '提交至内部出席人员安排';
  nodes[2].actions.push('cc'); nodes[2].ccEnabled = true;
  nodes[2].ccTiming = 'node_completed'; nodes[2].ccTargetIds = [11,12];
  nodes[2].note = '保留原备注'; nodes[3].actions.push('upload');
  nodes[3].submitButtonText = '提交至审核关闭';
  nodes[4].rollbackRule = { range: 'specified', targetNodeCode: 'EXEC', resubmitMode: 'normal' };
  return { nodes, sections: sections.map(key => ({key, name:key, required:true})), areaQualityMap: [], marker: 'preserve' };
};
async function fixture(options = {}) {
  const pg = new PGlite();
  await pg.exec(`
    CREATE TABLE sys_workflow_config (
      config_id bigint PRIMARY KEY,flow_name text,form_key smallint,status smallint,version varchar(32),
      config_json text,config_fingerprint varchar(255),del_flag varchar(20),update_by varchar(64),update_time timestamp(0));
    CREATE TABLE sys_workflow_config_snapshot (
      snapshot_id bigint,config_id bigint,version text,config_snapshot text,del_flag text);
    CREATE TABLE sys_workflow_instance (instance_id bigint,config_snapshot text,current_node_index int);
    CREATE TABLE sf_witness_notice (notice_id bigint,stage int,progress int);
  `);
  const first = oldConfig(); const second = oldConfig();
  options.modify?.(first,second);
  for (const [id,formKey,config,delFlag] of [[1,4,first,'0'],[2,8,second,'0'],[3,5,oldConfig(),'0'],[4,4,oldConfig(),'4']]) {
    await pg.query('INSERT INTO sys_workflow_config VALUES ($1,$2,$3,0,$4,$5,$6,$7,$8,$9)',
      [id,`流程${id}`,formKey,'26.11.4',JSON.stringify(config),`old-${id}`,delFlag,'original','2026-11-01 12:00:00']);
  }
  await pg.query("INSERT INTO sys_workflow_config_snapshot VALUES(10,1,'26.11.4',$1,'0')", [JSON.stringify(first)]);
  await pg.query('INSERT INTO sys_workflow_instance VALUES(10,$1,3)', [JSON.stringify(first)]);
  await pg.exec('INSERT INTO sf_witness_notice VALUES(10,3,60)');
  return pg;
}
const rows = async pg => (await pg.query('SELECT to_jsonb(c) AS row FROM sys_workflow_config c ORDER BY config_id')).rows;
const config = async (pg,id) => (await pg.query('SELECT config_json::jsonb AS config FROM sys_workflow_config WHERE config_id=$1',[id])).rows[0].config;
const expectFailure = async (pg,script,pattern) => {
  await assert.rejects(() => pg.exec(script), pattern);
  await pg.exec('ROLLBACK');
};
async function use(options,work) {
  const pg = await fixture(options);
  try { await work(pg); } finally { await pg.close(); }
}

test('两类定义合并为五节点，保留办理规则、按钮、抄送及备注，并重定向退回目标', async () => use({}, async pg => {
  const before = await rows(pg);
  const oldSnapshot = (await pg.query('SELECT * FROM sys_workflow_config_snapshot')).rows;
  const oldInstances = (await pg.query('SELECT * FROM sys_workflow_instance')).rows;
  const oldNotices = (await pg.query('SELECT * FROM sf_witness_notice')).rows;
  await pg.exec(forward);
  for (const id of [1,2]) {
    const changed = await config(pg,id);
    assert.equal(changed.nodes.length,5);
    assert.deepEqual(changed.nodes.map(n=>n.stage),[0,1,2,3,4]);
    assert.deepEqual(changed.sections.map(s=>s.key),['notice_entry','cust_attend','exec_entry','notice_close']);
    const merged = changed.nodes[2];
    assert.equal(merged.nodeCode,'INTERNAL'); assert.equal(merged.name,'内部出席安排及见证执行');
    assert.deepEqual(merged.sectionKeys,['exec_entry']); assert.equal(merged.deadlineDays,5);
    assert.deepEqual(merged.operatorConfigs,oldConfig().nodes[2].operatorConfigs);
    assert.equal(merged.signMode,0); assert.equal(merged.note,'保留原备注');
    assert.ok(merged.actions.includes('cc') && merged.actions.includes('upload') && merged.actions.includes('withdraw'));
    assert.equal(new Set(merged.actions).size,merged.actions.length);
    assert.deepEqual(merged.ccTargetIds,[11,12]);
    assert.equal(changed.nodes[3].rollbackRule.targetNodeCode,'INTERNAL');
    assert.equal(changed.nodes[1].submitButtonText,'提交至内部出席安排及见证执行');
    assert.equal(merged.submitButtonText,'提交至审核关闭'); assert.equal(changed.marker,'preserve');
  }
  assert.deepEqual((await rows(pg)).slice(2),before.slice(2));
  assert.deepEqual((await pg.query('SELECT * FROM sys_workflow_config_snapshot')).rows,oldSnapshot);
  assert.deepEqual((await pg.query('SELECT * FROM sys_workflow_instance')).rows,oldInstances);
  assert.deepEqual((await pg.query('SELECT * FROM sf_witness_notice')).rows,oldNotices);
  assert.equal((await pg.query('SELECT count(*)::int AS n FROM sf_witness_flow_merge_backup_20261126')).rows[0].n,2);
  assert.match((await rows(pg))[0].row.config_fingerprint,/^witness-merge-20261126:/);
  await pg.exec(verify);
}));

test('重复执行幂等且不覆盖首次备份，回滚恢复原记录并可重复回滚', async () => use({},async pg => {
  const original = await rows(pg); await pg.exec(forward); const after = await rows(pg);
  const backup = (await pg.query('SELECT * FROM sf_witness_flow_merge_backup_20261126 ORDER BY config_id')).rows;
  await pg.exec(forward); assert.deepEqual(await rows(pg),after);
  assert.deepEqual((await pg.query('SELECT * FROM sf_witness_flow_merge_backup_20261126 ORDER BY config_id')).rows,backup);
  await pg.exec(rollback); assert.deepEqual(await rows(pg),original);
  await pg.exec(rollback); assert.deepEqual(await rows(pg),original);
}));

test('不同办理规则阻断整批，前一条已准备的修改与备份DDL也回滚',async () => use({modify:(_,b)=>{
  b.nodes[3].operatorConfigs['3'].operatorRules[0].scopeId=999;
}},async pg=>{
  const before = await rows(pg); await expectFailure(pg,forward,/范围不同/);
  assert.deepEqual(await rows(pg),before);
  assert.equal((await pg.query("SELECT to_regclass('sf_witness_flow_merge_backup_20261126') AS name")).rows[0].name,null);
}));

test('不兼容抄送时机和非标准布局均阻断',async () => {
  for (const [modify,pattern] of [
    [(_,b)=>{b.nodes[3].actions.push('cc');b.nodes[3].ccTiming='node_entered';},/抄送时机不同/],
    [(_,b)=>{b.nodes[3].sectionKeys=['unknown'];},/区块或类型/],
  ]) await use({modify},async pg=>{const before=await rows(pg);await expectFailure(pg,forward,pattern);assert.deepEqual(await rows(pg),before);});
});

test('迁移后被编辑或发布时禁止自动回滚，保持整批不变',async () => use({},async pg=>{
  await pg.exec(forward); await pg.exec("UPDATE sys_workflow_config SET version='26.11.5',config_fingerprint='published-new' WHERE config_id=2");
  const before=await rows(pg); await expectFailure(pg,rollback,/已被保存\/发布\/修改/);assert.deepEqual(await rows(pg),before);
}));

test('原执行节点指定退回内部安排时，合并后改为退回客户节点',async () => use({modify:(a,b)=>{
  for(const cfg of [a,b]) {delete cfg.nodes[2].rollbackRule;cfg.nodes[3].rollbackRule={range:'specified',targetNodeCode:'INTERNAL',resubmitMode:'normal'};}
}},async pg=>{await pg.exec(forward);assert.equal((await config(pg,1)).nodes[2].rollbackRule.targetNodeCode,'CUSTOMER');}));


test('抄送名单可合并去重，停用草稿也转换且保持状态',async () => use({modify:(a,b)=>{
  for (const cfg of [a,b]) {cfg.nodes[3].actions.push('cc');cfg.nodes[3].ccEnabled=true;cfg.nodes[3].ccTiming='node_completed';cfg.nodes[3].ccTargetIds=[12,13];}
}},async pg=>{
  await pg.exec('UPDATE sys_workflow_config SET status=1 WHERE config_id=2');
  await pg.exec(forward);
  assert.deepEqual((await config(pg,2)).nodes[2].ccTargetIds,[11,12,13]);
  assert.equal((await rows(pg))[1].row.status,1);
}));

test('未知区块或重复区块不会被悄悄丢弃',async()=>{
  for (const modify of [(_,b)=>{b.sections.push({key:'custom'});},(_,b)=>{b.sections.push(b.sections[0]);}]) {
    await use({modify},async pg=>{
      const before=await rows(pg);await expectFailure(pg,forward,/包含未知区块/);assert.deepEqual(await rows(pg),before);
    });
  }
});


test('同一部门内原安排和执行人员不同，可保留双方并去重，规则行顺序不影响匹配',async()=>use({modify:(a,b)=>{
  for (const cfg of [a,b]) {
    const first = cfg.nodes[2].operatorConfigs['3'].operatorRules;
    const second = cfg.nodes[3].operatorConfigs['3'].operatorRules;
    first[0].staffIds=[127]; first[0].staff=['测试T3'];
    second[0].staffIds=[128,127]; second[0].staff=['测试T4','测试T3'];
    first.push({scopeId:228,staffIds:[137],staff:['质控甲']});
    second.push({scopeId:228,staffIds:[137],staff:['质控甲']});
    second.reverse();
  }
}},async pg=>{
  await pg.exec(forward);
  for(const id of [1,2]) {
    const merged=(await config(pg,id)).nodes[2];
    assert.equal(merged.signMode,0); assert.equal(merged.operatorStrategy,3);
    const rules=merged.operatorConfigs['3'].operatorRules;
    assert.deepEqual(rules[0].staffIds,[127,128]);
    assert.deepEqual(rules[0].staff,['测试T3','测试T4']);
    assert.deepEqual(rules[1].staffIds,[137]);
  }
}));

test('节点模式或办理角色不同仍阻断，不以合并名单掩盖权限边界变化',async()=>{
  for (const modify of [(_,b)=>{b.nodes[3].signMode=1;},(_,b)=>{b.nodes[3].roleId=999;}]) {
    await use({modify},async pg=>{const before=await rows(pg);await expectFailure(pg,forward,/角色或节点模式不同/);assert.deepEqual(await rows(pg),before);});
  }
});

(async()=>{
  for(const {name,fn} of cases) {await fn();console.log(`PASS ${name}`);}
  console.log(`${cases.length} PostgreSQL migration regression scenarios passed`);
})().catch(error=>{console.error(error);process.exitCode=1;});
