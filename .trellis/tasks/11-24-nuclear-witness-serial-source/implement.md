# 实施及检查

1. 改共享序号解析、下达任务匹配和必要前序范围；同步通知取源调用。
2. 改核电来源保存/流程提交保护与Mapper字段读取；不新增数据库结构。
3. 测试序号定位、唯一性、模板变化和歧义、同工序多任务、重导入、引用保护、未知与后序异常、连续批量和部分失败真实回滚；保留并发锁回归。
4. 定向Maven覆盖Nuclear/InternalWitness/WitnessNotice调用方，修复真实失败并检查diff。
5. 更新后端契约与主任务验收，检查本轮进程退出，列出实际验证及未验证范围。

测试命令：mvn.cmd -pl liangyu-system -am "-Dtest=*Nuclear*,*InternalWitness*,*WitnessNotice*" "-Dsurefire.failIfNoSpecifiedTests=false" test。

环境：POM要求JDK21、Spring Boot4.0.6，当前java来自D:/developeTools/Java/jdk-21.0.11，Maven3.9.9。测试前已有8080/PID28424（IDE后端）、8000/PID34424（前端），不重启不终止。Maven以前台会话运行，退出后核查本轮子进程，无新增后台业务服务。
