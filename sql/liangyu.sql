-- ----------------------------
-- 1銆侀儴闂ㄨ〃
-- ----------------------------
drop table if exists sys_dept;
create table sys_dept (
  dept_id           bigint(20)      not null auto_increment    comment '閮ㄩ棬id',
  parent_id         bigint(20)      default 0                  comment '鐖堕儴闂╥d',
  ancestors         varchar(50)     default ''                 comment '绁栫骇鍒楄〃',
  dept_name         varchar(30)     default ''                 comment '閮ㄩ棬鍚嶇О',
  short_name        varchar(30)     default ''                 comment '绠€绉?,
  order_num         int(4)          default 0                  comment '鏄剧ず椤哄簭',
  leader            varchar(20)     default null               comment '璐熻矗浜?,
  phone             varchar(11)     default null               comment '鑱旂郴鐢佃瘽',
  email             varchar(50)     default null               comment '閭',
  status            char(1)         default '0'                comment '閮ㄩ棬鐘舵€侊紙0姝ｅ父 1鍋滅敤锛?,
  del_flag          varchar(20)         default '0'                comment '删除标记：0未删除，删除后写入本行自增主键值',
  create_by         varchar(64)     default ''                 comment '鍒涘缓鑰?,
  create_time 	    datetime                                   comment '鍒涘缓鏃堕棿',
  update_by         varchar(64)     default ''                 comment '鏇存柊鑰?,
  update_time       datetime                                   comment '鏇存柊鏃堕棿',
  primary key (dept_id)
) engine=innodb auto_increment=200 comment = '閮ㄩ棬琛?;

-- ----------------------------
-- 鍒濆鍖?閮ㄩ棬琛ㄦ暟鎹?
-- ----------------------------
insert into sys_dept values(100,  0,   '0',          '閲忚獕绉戞妧',   '閲忚獕绉戞妧', 0, '閲忚獕', '15888888888', 'ry@qq.com', '0', '0', 'admin', sysdate(), '', null);
insert into sys_dept values(101,  100, '0,100',      '娣卞湷鎬诲叕鍙?, '娣卞湷', 1, '閲忚獕', '15888888888', 'ry@qq.com', '0', '0', 'admin', sysdate(), '', null);
insert into sys_dept values(102,  100, '0,100',      '闀挎矙鍒嗗叕鍙?, '闀挎矙', 2, '閲忚獕', '15888888888', 'ry@qq.com', '0', '0', 'admin', sysdate(), '', null);
insert into sys_dept values(103,  101, '0,100,101',  '鐮斿彂閮ㄩ棬',   '鐮斿彂', 1, '閲忚獕', '15888888888', 'ry@qq.com', '0', '0', 'admin', sysdate(), '', null);
insert into sys_dept values(104,  101, '0,100,101',  '甯傚満閮ㄩ棬',   '甯傚満', 2, '閲忚獕', '15888888888', 'ry@qq.com', '0', '0', 'admin', sysdate(), '', null);
insert into sys_dept values(105,  101, '0,100,101',  '娴嬭瘯閮ㄩ棬',   '娴嬭瘯', 3, '閲忚獕', '15888888888', 'ry@qq.com', '0', '0', 'admin', sysdate(), '', null);
insert into sys_dept values(106,  101, '0,100,101',  '璐㈠姟閮ㄩ棬',   '璐㈠姟', 4, '閲忚獕', '15888888888', 'ry@qq.com', '0', '0', 'admin', sysdate(), '', null);
insert into sys_dept values(107,  101, '0,100,101',  '杩愮淮閮ㄩ棬',   '杩愮淮', 5, '閲忚獕', '15888888888', 'ry@qq.com', '0', '0', 'admin', sysdate(), '', null);
insert into sys_dept values(108,  102, '0,100,102',  '甯傚満閮ㄩ棬',   '甯傚満', 1, '閲忚獕', '15888888888', 'ry@qq.com', '0', '0', 'admin', sysdate(), '', null);
insert into sys_dept values(109,  102, '0,100,102',  '璐㈠姟閮ㄩ棬',   '璐㈠姟', 2, '閲忚獕', '15888888888', 'ry@qq.com', '0', '0', 'admin', sysdate(), '', null);


-- ----------------------------
-- 2銆佺敤鎴蜂俊鎭〃
-- ----------------------------
drop table if exists sys_user;
create table sys_user (
  user_id           bigint(20)      not null auto_increment    comment '鐢ㄦ埛ID',
  employee_no       varchar(30)     default ''                 comment '宸ュ彿',
  dept_id           bigint(20)      default null               comment '閮ㄩ棬ID',
  user_name         varchar(30)     not null                   comment '鐢ㄦ埛璐﹀彿',
  nick_name         varchar(30)     not null                   comment '鐢ㄦ埛鏄电О',
  user_type         varchar(2)      default '00'               comment '鐢ㄦ埛绫诲瀷锛?0鍐呴儴 01澶栭儴锛?,
  external_company_name varchar(100) default ''                comment '澶栭儴鍏徃',
  external_dept_name varchar(100) default ''                   comment '澶栭儴閮ㄩ棬',
  email             varchar(50)     default ''                 comment '鐢ㄦ埛閭',
  phonenumber       varchar(11)     default ''                 comment '鎵嬫満鍙风爜',
  telephone_extension varchar(20)   default ''                 comment '鐢佃瘽鍒嗘満鍙?,
  sex               char(1)         default '0'                comment '鐢ㄦ埛鎬у埆锛?鐢?1濂?2鏈煡锛?,
  avatar            varchar(100)    default ''                 comment '澶村儚鍦板潃',
  password          varchar(100)    default ''                 comment '瀵嗙爜',
  status            char(1)         default '0'                comment '璐﹀彿鐘舵€侊紙0姝ｅ父 1鍋滅敤锛?,
  active_flag       char(1)         default 'Y'                comment '鏄惁婵€娲伙紙Y鏄?N鍚︼級',
  del_flag          varchar(20)         default '0'                comment '删除标记：0未删除，删除后写入本行自增主键值',
  login_ip          varchar(128)    default ''                 comment '鏈€鍚庣櫥褰旾P',
  login_date        datetime                                   comment '鏈€鍚庣櫥褰曟椂闂?,
  pwd_update_date   datetime                                   comment '瀵嗙爜鏈€鍚庢洿鏂版椂闂?,
  create_by         varchar(64)     default ''                 comment '鍒涘缓鑰?,
  create_time       datetime                                   comment '鍒涘缓鏃堕棿',
  update_by         varchar(64)     default ''                 comment '鏇存柊鑰?,
  update_time       datetime                                   comment '鏇存柊鏃堕棿',
  remark            varchar(500)    default null               comment '澶囨敞',
  primary key (user_id)
) engine=innodb auto_increment=100 comment = '鐢ㄦ埛淇℃伅琛?;

-- ----------------------------
-- 鍒濆鍖?鐢ㄦ埛淇℃伅琛ㄦ暟鎹?
-- ----------------------------
insert into sys_user values(1,  'A0001', 103, 'admin', '閲忚獕', '00', '', '', 'ry@163.com', '15888888888', '', '1', '', '$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2', '0', 'Y', '0', '127.0.0.1', sysdate(), sysdate(), 'admin', sysdate(), '', null, '绠＄悊鍛?);
insert into sys_user values(2,  'A0002', 105, 'ry',    '閲忚獕', '00', '', '', 'ry@qq.com',  '15666666666', '', '1', '', '$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2', '0', 'Y', '0', '127.0.0.1', sysdate(), sysdate(), 'admin', sysdate(), '', null, '娴嬭瘯鍛?);


-- ----------------------------
-- 4銆佽鑹蹭俊鎭〃
-- ----------------------------
drop table if exists sys_role;
create table sys_role (
  role_id              bigint(20)      not null auto_increment    comment '瑙掕壊ID',
  role_name            varchar(30)     not null                   comment '瑙掕壊鍚嶇О',
  role_key             varchar(100)    not null                   comment '瑙掕壊鏉冮檺瀛楃涓?,
  role_sort            int(4)          not null                   comment '鏄剧ず椤哄簭',
  data_scope           char(1)         default '1'                comment '鏁版嵁鑼冨洿锛?锛氬叏閮ㄦ暟鎹潈闄?2锛氳嚜瀹氭暟鎹潈闄?3锛氭湰閮ㄩ棬鏁版嵁鏉冮檺 4锛氭湰閮ㄩ棬鍙婁互涓嬫暟鎹潈闄愶級',
  menu_check_strictly  tinyint(1)      default 1                  comment '鑿滃崟鏍戦€夋嫨椤规槸鍚﹀叧鑱旀樉绀?,
  dept_check_strictly  tinyint(1)      default 1                  comment '閮ㄩ棬鏍戦€夋嫨椤规槸鍚﹀叧鑱旀樉绀?,
  status               char(1)         not null                   comment '瑙掕壊鐘舵€侊紙0姝ｅ父 1鍋滅敤锛?,
  del_flag             varchar(20)         default '0'                comment '删除标记：0未删除，删除后写入本行自增主键值',
  create_by            varchar(64)     default ''                 comment '鍒涘缓鑰?,
  create_time          datetime                                   comment '鍒涘缓鏃堕棿',
  update_by            varchar(64)     default ''                 comment '鏇存柊鑰?,
  update_time          datetime                                   comment '鏇存柊鏃堕棿',
  remark               varchar(500)    default null               comment '澶囨敞',
  primary key (role_id)
) engine=innodb auto_increment=100 comment = '瑙掕壊淇℃伅琛?;

-- ----------------------------
-- 鍒濆鍖?瑙掕壊淇℃伅琛ㄦ暟鎹?
-- ----------------------------
insert into sys_role values('1', '瓒呯骇绠＄悊鍛?,  'admin',  1, 1, 1, 1, '0', '0', 'admin', sysdate(), '', null, '瓒呯骇绠＄悊鍛?);
insert into sys_role values('2', '鏅€氳鑹?,    'common', 2, 2, 1, 1, '0', '0', 'admin', sysdate(), '', null, '鏅€氳鑹?);


-- ----------------------------
-- 5銆佽彍鍗曟潈闄愯〃
-- ----------------------------
drop table if exists sys_menu;
create table sys_menu (
  menu_id           bigint(20)      not null auto_increment    comment '鑿滃崟ID',
  menu_name         varchar(50)     not null                   comment '鑿滃崟鍚嶇О',
  parent_id         bigint(20)      default 0                  comment '鐖惰彍鍗旾D',
  order_num         int(4)          default 0                  comment '鏄剧ず椤哄簭',
  path              varchar(200)    default ''                 comment '璺敱鍦板潃',
  component         varchar(255)    default null               comment '缁勪欢璺緞',
  query             varchar(255)    default null               comment '璺敱鍙傛暟',
  route_name        varchar(50)     default ''                 comment '璺敱鍚嶇О',
  is_frame          int(1)          default 1                  comment '鏄惁涓哄閾撅紙0鏄?1鍚︼級',
  is_cache          int(1)          default 0                  comment '鏄惁缂撳瓨锛?缂撳瓨 1涓嶇紦瀛橈級',
  menu_type         char(1)         default ''                 comment '鑿滃崟绫诲瀷锛圡鐩綍 C鑿滃崟 F鎸夐挳锛?,
  visible           char(1)         default 0                  comment '鑿滃崟鐘舵€侊紙0鏄剧ず 1闅愯棌锛?,
  status            char(1)         default 0                  comment '鑿滃崟鐘舵€侊紙0姝ｅ父 1鍋滅敤锛?,
  del_flag          varchar(20)     default '0'                comment '删除标记：0未删除，删除后写入本行自增主键值',
  perms             varchar(100)    default null               comment '鏉冮檺鏍囪瘑',
  icon              varchar(100)    default '#'                comment '鑿滃崟鍥炬爣',
  create_by         varchar(64)     default ''                 comment '鍒涘缓鑰?,
  create_time       datetime                                   comment '鍒涘缓鏃堕棿',
  update_by         varchar(64)     default ''                 comment '鏇存柊鑰?,
  update_time       datetime                                   comment '鏇存柊鏃堕棿',
  remark            varchar(500)    default ''                 comment '澶囨敞',
  primary key (menu_id)
) engine=innodb auto_increment=143 comment = '鑿滃崟鏉冮檺琛?;

-- ----------------------------
-- 鍒濆鍖?鑿滃崟淇℃伅琛ㄦ暟鎹?
-- ----------------------------
-- 涓€绾ц彍鍗?
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('1', '绯荤粺绠＄悊', '0', '1', 'system',           null, '', '', 1, 0, 'M', '0', '0', '', 'system',   'admin', sysdate(), '', null, '绯荤粺绠＄悊鐩綍');
-- 浜岀骇鑿滃崟
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('100',  '鐢ㄦ埛绠＄悊', '1',   '1', 'user',       'system/user/index',        '', '', 1, 0, 'C', '0', '0', 'system:user:list',        'user',          'admin', sysdate(), '', null, '鐢ㄦ埛绠＄悊鑿滃崟');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('101',  '瑙掕壊绠＄悊', '1',   '2', 'role',       'system/role/index',        '', '', 1, 0, 'C', '0', '0', 'system:role:list',        'peoples',       'admin', sysdate(), '', null, '瑙掕壊绠＄悊鑿滃崟');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('102',  '鑿滃崟绠＄悊', '1',   '3', 'menu',       'system/menu/index',        '', '', 1, 0, 'C', '0', '0', 'system:menu:list',        'tree-table',    'admin', sysdate(), '', null, '鑿滃崟绠＄悊鑿滃崟');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('103',  '閮ㄩ棬绠＄悊', '1',   '4', 'dept',       'system/dept/index',        '', '', 1, 0, 'C', '0', '0', 'system:dept:list',        'tree',          'admin', sysdate(), '', null, '閮ㄩ棬绠＄悊鑿滃崟');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('104',  '瀛楀吀绠＄悊', '1',   '6', 'dict',       'system/dict/index',        '', '', 1, 0, 'C', '0', '0', 'system:dict:list',        'dict',          'admin', sysdate(), '', null, '瀛楀吀绠＄悊鑿滃崟');
-- 涓夌骇鑿滃崟
-- 鐢ㄦ埛绠＄悊鎸夐挳
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('107', '鐢ㄦ埛鏌ヨ', '100', '1',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:user:query',          '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('108', '鐢ㄦ埛鏂板', '100', '2',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:user:add',            '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('109', '鐢ㄦ埛淇敼', '100', '3',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:user:edit',           '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('110', '鐢ㄦ埛鍒犻櫎', '100', '4',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:user:remove',         '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('111', '鐢ㄦ埛瀵煎嚭', '100', '5',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:user:export',         '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('112', '鐢ㄦ埛瀵煎叆', '100', '6',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:user:import',         '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('113', '閲嶇疆瀵嗙爜', '100', '7',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:user:resetPwd',       '#', 'admin', sysdate(), '', null, '');
-- 瑙掕壊绠＄悊鎸夐挳
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('114', '瑙掕壊鏌ヨ', '101', '1',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:role:query',          '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('115', '瑙掕壊鏂板', '101', '2',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:role:add',            '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('116', '瑙掕壊淇敼', '101', '3',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:role:edit',           '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('117', '瑙掕壊鍒犻櫎', '101', '4',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:role:remove',         '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('118', '瑙掕壊瀵煎嚭', '101', '5',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:role:export',         '#', 'admin', sysdate(), '', null, '');
-- 鑿滃崟绠＄悊鎸夐挳
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('119', '鑿滃崟鏌ヨ', '102', '1',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:menu:query',          '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('120', '鑿滃崟鏂板', '102', '2',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:menu:add',            '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('121', '鑿滃崟淇敼', '102', '3',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:menu:edit',           '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('122', '鑿滃崟鍒犻櫎', '102', '4',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:menu:remove',         '#', 'admin', sysdate(), '', null, '');
-- 閮ㄩ棬绠＄悊鎸夐挳
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('123', '閮ㄩ棬鏌ヨ', '103', '1',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:dept:query',          '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('124', '閮ㄩ棬鏂板', '103', '2',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:dept:add',            '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('125', '閮ㄩ棬淇敼', '103', '3',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:dept:edit',           '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('126', '閮ㄩ棬鍒犻櫎', '103', '4',  '', '', '', '', 1, 0, 'F', '0', '0', 'system:dept:remove',         '#', 'admin', sysdate(), '', null, '');
-- 瀛楀吀绠＄悊鎸夐挳
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('127', '瀛楀吀鏌ヨ', '104', '1', '#', '', '', '', 1, 0, 'F', '0', '0', 'system:dict:query',          '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('128', '瀛楀吀鏂板', '104', '2', '#', '', '', '', 1, 0, 'F', '0', '0', 'system:dict:add',            '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('129', '瀛楀吀淇敼', '104', '3', '#', '', '', '', 1, 0, 'F', '0', '0', 'system:dict:edit',           '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('130', '瀛楀吀鍒犻櫎', '104', '4', '#', '', '', '', 1, 0, 'F', '0', '0', 'system:dict:remove',         '#', 'admin', sysdate(), '', null, '');
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('131', '瀛楀吀瀵煎嚭', '104', '5', '#', '', '', '', 1, 0, 'F', '0', '0', 'system:dict:export',         '#', 'admin', sysdate(), '', null, '');
-- 閫氱煡鍏憡鎸夐挳
-- 鎿嶄綔鏃ュ織鎸夐挳
-- 鐧诲綍鏃ュ織鎸夐挳
-- 鍦ㄧ嚎鐢ㄦ埛鎸夐挳
-- 瀹氭椂浠诲姟鎸夐挳
-- 浠ｇ爜鐢熸垚鎸夐挳


-- ----------------------------
-- 6銆佺敤鎴峰拰瑙掕壊鍏宠仈琛? 鐢ㄦ埛N-1瑙掕壊
-- ----------------------------
drop table if exists sys_user_role;
create table sys_user_role (
  user_id   bigint(20) not null comment '鐢ㄦ埛ID',
  role_id   bigint(20) not null comment '瑙掕壊ID',
  primary key(user_id, role_id)
) engine=innodb comment = '鐢ㄦ埛鍜岃鑹插叧鑱旇〃';

-- ----------------------------
-- 鍒濆鍖?鐢ㄦ埛鍜岃鑹插叧鑱旇〃鏁版嵁
-- ----------------------------
insert into sys_user_role values ('1', '1');
insert into sys_user_role values ('2', '2');


-- ----------------------------
-- 7銆佽鑹插拰鑿滃崟鍏宠仈琛? 瑙掕壊1-N鑿滃崟
-- ----------------------------
drop table if exists sys_role_menu;
create table sys_role_menu (
  role_id   bigint(20) not null comment '瑙掕壊ID',
  menu_id   bigint(20) not null comment '鑿滃崟ID',
  primary key(role_id, menu_id)
) engine=innodb comment = '瑙掕壊鍜岃彍鍗曞叧鑱旇〃';

-- ----------------------------
-- 鍒濆鍖?瑙掕壊鍜岃彍鍗曞叧鑱旇〃鏁版嵁
-- ----------------------------
insert into sys_role_menu values ('2', '1');
insert into sys_role_menu values ('2', '100');
insert into sys_role_menu values ('2', '101');
insert into sys_role_menu values ('2', '102');
insert into sys_role_menu values ('2', '103');
insert into sys_role_menu values ('2', '104');
insert into sys_role_menu values ('2', '107');
insert into sys_role_menu values ('2', '108');
insert into sys_role_menu values ('2', '109');
insert into sys_role_menu values ('2', '110');
insert into sys_role_menu values ('2', '111');
insert into sys_role_menu values ('2', '112');
insert into sys_role_menu values ('2', '113');
insert into sys_role_menu values ('2', '114');
insert into sys_role_menu values ('2', '115');
insert into sys_role_menu values ('2', '116');
insert into sys_role_menu values ('2', '117');
insert into sys_role_menu values ('2', '118');
insert into sys_role_menu values ('2', '119');
insert into sys_role_menu values ('2', '120');
insert into sys_role_menu values ('2', '121');
insert into sys_role_menu values ('2', '122');
insert into sys_role_menu values ('2', '123');
insert into sys_role_menu values ('2', '124');
insert into sys_role_menu values ('2', '125');
insert into sys_role_menu values ('2', '126');
insert into sys_role_menu values ('2', '127');
insert into sys_role_menu values ('2', '128');
insert into sys_role_menu values ('2', '129');
insert into sys_role_menu values ('2', '130');
insert into sys_role_menu values ('2', '131');

-- ----------------------------
-- 8銆佽鑹插拰閮ㄩ棬鍏宠仈琛? 瑙掕壊1-N閮ㄩ棬
-- ----------------------------
drop table if exists sys_role_dept;
create table sys_role_dept (
  role_id   bigint(20) not null comment '瑙掕壊ID',
  dept_id   bigint(20) not null comment '閮ㄩ棬ID',
  primary key(role_id, dept_id)
) engine=innodb comment = '瑙掕壊鍜岄儴闂ㄥ叧鑱旇〃';

-- ----------------------------
-- 鍒濆鍖?瑙掕壊鍜岄儴闂ㄥ叧鑱旇〃鏁版嵁
-- ----------------------------
insert into sys_role_dept values ('2', '100');
insert into sys_role_dept values ('2', '101');
insert into sys_role_dept values ('2', '105');


-- ----------------------------
-- 11銆佸瓧鍏哥被鍨嬭〃
-- ----------------------------
drop table if exists sys_dict_type;
create table sys_dict_type
(
  dict_id          bigint(20)      not null auto_increment    comment '瀛楀吀涓婚敭',
  dict_name        varchar(100)    default ''                 comment '瀛楀吀鍚嶇О',
  dict_type        varchar(100)    default ''                 comment '瀛楀吀绫诲瀷',
  status           char(1)         default '0'                comment '鐘舵€侊紙0姝ｅ父 1鍋滅敤锛?,
  del_flag         varchar(20)     default '0'                comment '删除标记：0未删除，删除后写入本行自增主键值',
  create_by        varchar(64)     default ''                 comment '鍒涘缓鑰?,
  create_time      datetime                                   comment '鍒涘缓鏃堕棿',
  update_by        varchar(64)     default ''                 comment '鏇存柊鑰?,
  update_time      datetime                                   comment '鏇存柊鏃堕棿',
  remark           varchar(500)    default null               comment '澶囨敞',
  primary key (dict_id),
  unique (dict_type, del_flag)
) engine=innodb auto_increment=100 comment = '瀛楀吀绫诲瀷琛?;

insert into sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) values(1,  '鐢ㄦ埛鎬у埆', 'sys_user_sex',        '0', 'admin', sysdate(), '', null, '鐢ㄦ埛鎬у埆鍒楄〃');
insert into sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) values(2,  '鑿滃崟鐘舵€?, 'sys_show_hide',       '0', 'admin', sysdate(), '', null, '鑿滃崟鐘舵€佸垪琛?);
insert into sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) values(3,  '绯荤粺寮€鍏?, 'sys_normal_disable',  '0', 'admin', sysdate(), '', null, '绯荤粺寮€鍏冲垪琛?);
insert into sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) values(6,  '绯荤粺鏄惁', 'sys_yes_no',          '0', 'admin', sysdate(), '', null, '绯荤粺鏄惁鍒楄〃');
insert into sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) values(9,  '鎿嶄綔绫诲瀷', 'sys_oper_type',       '0', 'admin', sysdate(), '', null, '鎿嶄綔绫诲瀷鍒楄〃');
insert into sys_dict_type (dict_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) values(10, '绯荤粺鐘舵€?, 'sys_common_status',   '0', 'admin', sysdate(), '', null, '鐧诲綍鐘舵€佸垪琛?);


-- ----------------------------
-- 12銆佸瓧鍏告暟鎹〃
-- ----------------------------
drop table if exists sys_dict_data;
create table sys_dict_data
(
  dict_code        bigint(20)      not null auto_increment    comment '瀛楀吀缂栫爜',
  dict_sort        int(4)          default 0                  comment '瀛楀吀鎺掑簭',
  dict_label       varchar(100)    default ''                 comment '瀛楀吀鏍囩',
  dict_value       varchar(100)    default ''                 comment '瀛楀吀閿€?,
  dict_type        varchar(100)    default ''                 comment '瀛楀吀绫诲瀷',
  css_class        varchar(100)    default null               comment '鏍峰紡灞炴€э紙鍏朵粬鏍峰紡鎵╁睍锛?,
  list_class       varchar(100)    default null               comment '琛ㄦ牸鍥炴樉鏍峰紡',
  is_default       char(1)         default 'N'                comment '鏄惁榛樿锛圷鏄?N鍚︼級',
  status           char(1)         default '0'                comment '鐘舵€侊紙0姝ｅ父 1鍋滅敤锛?,
  del_flag         varchar(20)     default '0'                comment '删除标记：0未删除，删除后写入本行自增主键值',
  create_by        varchar(64)     default ''                 comment '鍒涘缓鑰?,
  create_time      datetime                                   comment '鍒涘缓鏃堕棿',
  update_by        varchar(64)     default ''                 comment '鏇存柊鑰?,
  update_time      datetime                                   comment '鏇存柊鏃堕棿',
  remark           varchar(500)    default null               comment '澶囨敞',
  primary key (dict_code)
) engine=innodb auto_increment=100 comment = '瀛楀吀鏁版嵁琛?;

insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(1,  1,  '鐢?,       '0',       'sys_user_sex',        '',   '',        'Y', '0', 'admin', sysdate(), '', null, '鎬у埆鐢?);
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(2,  2,  '濂?,       '1',       'sys_user_sex',        '',   '',        'N', '0', 'admin', sysdate(), '', null, '鎬у埆濂?);
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(3,  3,  '鏈煡',     '2',       'sys_user_sex',        '',   '',        'N', '0', 'admin', sysdate(), '', null, '鎬у埆鏈煡');
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(4,  1,  '鏄剧ず',     '0',       'sys_show_hide',       '',   'primary', 'Y', '0', 'admin', sysdate(), '', null, '鏄剧ず鑿滃崟');
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(5,  2,  '闅愯棌',     '1',       'sys_show_hide',       '',   'danger',  'N', '0', 'admin', sysdate(), '', null, '闅愯棌鑿滃崟');
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(6,  1,  '姝ｅ父',     '0',       'sys_normal_disable',  '',   'primary', 'Y', '0', 'admin', sysdate(), '', null, '姝ｅ父鐘舵€?);
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(7,  2,  '鍋滅敤',     '1',       'sys_normal_disable',  '',   'danger',  'N', '0', 'admin', sysdate(), '', null, '鍋滅敤鐘舵€?);
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(12, 1,  '鏄?,       'Y',       'sys_yes_no',          '',   'primary', 'Y', '0', 'admin', sysdate(), '', null, '绯荤粺榛樿鏄?);
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(13, 2,  '鍚?,       'N',       'sys_yes_no',          '',   'danger',  'N', '0', 'admin', sysdate(), '', null, '绯荤粺榛樿鍚?);
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(18, 99, '鍏朵粬',     '0',       'sys_oper_type',       '',   'info',    'N', '0', 'admin', sysdate(), '', null, '鍏朵粬鎿嶄綔');
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(19, 1,  '鏂板',     '1',       'sys_oper_type',       '',   'info',    'N', '0', 'admin', sysdate(), '', null, '鏂板鎿嶄綔');
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(20, 2,  '淇敼',     '2',       'sys_oper_type',       '',   'info',    'N', '0', 'admin', sysdate(), '', null, '淇敼鎿嶄綔');
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(21, 3,  '鍒犻櫎',     '3',       'sys_oper_type',       '',   'danger',  'N', '0', 'admin', sysdate(), '', null, '鍒犻櫎鎿嶄綔');
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(22, 4,  '鎺堟潈',     '4',       'sys_oper_type',       '',   'primary', 'N', '0', 'admin', sysdate(), '', null, '鎺堟潈鎿嶄綔');
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(23, 5,  '瀵煎嚭',     '5',       'sys_oper_type',       '',   'warning', 'N', '0', 'admin', sysdate(), '', null, '瀵煎嚭鎿嶄綔');
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(24, 6,  '瀵煎叆',     '6',       'sys_oper_type',       '',   'warning', 'N', '0', 'admin', sysdate(), '', null, '瀵煎叆鎿嶄綔');
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(25, 7,  '寮洪€€',     '7',       'sys_oper_type',       '',   'danger',  'N', '0', 'admin', sysdate(), '', null, '寮洪€€鎿嶄綔');
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(26, 8,  '鐢熸垚浠ｇ爜', '8',       'sys_oper_type',       '',   'warning', 'N', '0', 'admin', sysdate(), '', null, '鐢熸垚鎿嶄綔');
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(27, 9,  '娓呯┖鏁版嵁', '9',       'sys_oper_type',       '',   'danger',  'N', '0', 'admin', sysdate(), '', null, '娓呯┖鎿嶄綔');
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(28, 1,  '鎴愬姛',     '0',       'sys_common_status',   '',   'primary', 'N', '0', 'admin', sysdate(), '', null, '姝ｅ父鐘舵€?);
insert into sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) values(29, 2,  '澶辫触',     '1',       'sys_common_status',   '',   'danger',  'N', '0', 'admin', sysdate(), '', null, '鍋滅敤鐘舵€?);


