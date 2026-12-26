-- 开发环境示例场景（可选执行）
-- 真实场景数据可以从历史系统导入，导入时设置 source_type='import'、external_id
USE smart_home;

INSERT IGNORE INTO scene
    (user_id, name, description, aliases, room, actions, risk_level, source_type)
VALUES
(1, '观影模式', '打开客厅灯光并拉上窗帘，营造观影氛围', '看电影,电影模式,看片,观影', '客厅',
 '[{"device_name":"客厅主灯","power":"on","brightness":30},{"device_name":"客厅窗帘","position":10}]', 0, 'seed'),

(1, '回家模式', '打开客厅灯和窗帘', '回家,到家,我回来了', '客厅',
 '[{"device_name":"客厅主灯","power":"on","brightness":70},{"device_name":"客厅窗帘","position":100}]', 0, 'seed'),

(1, '离家模式', '关闭灯光和窗帘', '出门,离家,我走了', NULL,
 '[{"device_name":"客厅主灯","power":"off"},{"device_name":"客厅窗帘","position":0}]', 1, 'seed'),

(1, '睡眠模式', '关闭客厅灯，卧室保留低亮度', '睡觉,晚安,要睡了,睡了', NULL,
 '[{"device_name":"客厅主灯","power":"off"},{"device_name":"卧室灯","power":"on","brightness":20}]', 1, 'seed'),

(1, '阅读模式', '客厅主灯调到适合阅读的亮度', '看书,阅读,读书', '客厅',
 '[{"device_name":"客厅主灯","power":"on","brightness":80,"color_temp":4000}]', 0, 'seed'),

(1, '起床模式', '卧室灯渐亮并拉开窗帘', '起床,早上好,我醒了', '卧室',
 '[{"device_name":"卧室灯","power":"on","brightness":60,"color_temp":5000},{"device_name":"卧室窗帘","position":100}]', 0, 'seed'),

(1, '全屋关灯', '关闭所有房间的灯光', '关掉所有灯,全屋关灯,全部关灯', NULL,
 '[{"device_name":"客厅主灯","power":"off"},{"device_name":"卧室灯","power":"off"}]', 1, 'seed');

-- 设备别名：entity_id 按实际 HA 环境修改
INSERT INTO device
    (user_id, entity_id, friendly_name, domain, room, aliases, capabilities, enabled)
VALUES
    (1, 'light.192_168_132_19', '客厅灯', 'light', '客厅',
     '客厅灯,客厅主灯,主灯,顶灯,大灯',
     '{"supported_color_modes":["brightness"]}', 1) AS new
ON DUPLICATE KEY UPDATE
    friendly_name = new.friendly_name,
    domain = new.domain,
    room = new.room,
    aliases = new.aliases,
    capabilities = new.capabilities,
    enabled = new.enabled;

-- 宿舍灯（当前实际可用的 Yeelight）
INSERT INTO device
    (user_id, entity_id, friendly_name, domain, room, aliases, capabilities, enabled)
VALUES
    (1, 'light.192_168_183_208', '宿舍1', 'light', '宿舍',
     '宿舍1,宿舍灯,宿舍的灯,宿舍灯泡,宿舍区域灯,宿舍',
     '{"supported_color_modes":["brightness"]}', 1) AS new
ON DUPLICATE KEY UPDATE
    friendly_name = new.friendly_name,
    domain = new.domain,
    room = new.room,
    aliases = new.aliases,
    capabilities = new.capabilities,
    enabled = new.enabled;
