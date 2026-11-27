<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S3776 buildConfiguration 拆函数、S3358 端口映射化-->
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB 连接/API 配置内联 :rules 全部补 prop（原无 prop 校验不注册，API
类型可保存空定义）；名称口径 128→100 对齐 DDL //@AI-GEN:2026-10-23 [FIX] by [GLM] CHB -
支持复制模式预填配置但按新增数据源提交 //@AI-GEN:2026-11-10 [MOD] by [GLM] CHB - 移除 API
数据源「更新调度」区块（更新频率/更新方式/起止时间/立即刷新按钮及 apiSchedule 序列化与回显），用户确认弃用该
UI；后端调度器保留但无 UI 入口后不再有新增 schedule
<template>
  <el-dialog
    v-model="visible"
    :title="isEdit ? '编辑数据源' : '新增数据源'"
    width="680px"
    top="6vh"
    class="datasource-form-dialog"
    modal-class="datasource-form-dialog-overlay"
    destroy-on-close
    @closed="handleClosed"
  >
    <el-form
      @submit.prevent
      ref="formRef"
      :model="formData"
      :rules="formRules"
      label-width="100px"
      label-position="top"
    >
      <!-- 基本信息 -->
      <el-form-item label="数据源名称" prop="name">
        <!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB maxlength 128→100 对齐 DDL dw_datasource.name varchar(100)-->
        <el-input v-model="formData.name" placeholder="请输入数据源名称" maxlength="100" show-word-limit />
      </el-form-item>

      <el-form-item label="描述" prop="description">
        <el-input
          v-model="formData.description"
          type="textarea"
          :rows="3"
          maxlength="1000"
          show-word-limit
          placeholder="可选，描述该数据源用途（不超过1000字）"
        />
      </el-form-item>

      <el-form-item label="数据源类型" prop="type">
        <el-radio-group v-model="formData.type" :disabled="isEdit" @change="handleTypeChange">
          <el-radio-button value="mysql">
            <el-icon><Coin /></el-icon> MySQL
          </el-radio-button>
          <el-radio-button value="postgresql">
            <el-icon><Coin /></el-icon> PostgreSQL
          </el-radio-button>
          <el-radio-button value="opengauss">
            <el-icon><Coin /></el-icon> OpenGauss
          </el-radio-button>
          <el-radio-button value="doris">
            <el-icon><Coin /></el-icon> Doris
          </el-radio-button>
          <el-radio-button value="api">
            <el-icon><Link /></el-icon> API
          </el-radio-button>
        </el-radio-group>
      </el-form-item>

      <!-- MySQL / PostgreSQL / OpenGauss / Doris 配置 -->
      <template
        v-if="
          formData.type === 'mysql' ||
          formData.type === 'postgresql' ||
          formData.type === 'opengauss' ||
          formData.type === 'doris'
        "
      >
        <el-divider content-position="left">{{ getDsDisplayName() }} 连接配置</el-divider>
        <!--AI-GEN:2026-10-16 [NEW] by [GLM] ZR（连接方式：主机名 / JDBC URL 直连）-->
        <el-form-item
          v-if="formData.type === 'mysql' || formData.type === 'postgresql' || formData.type === 'opengauss'"
          label="连接方式"
        >
          <el-radio-group v-model="mysqlConfig.connectionType">
            <el-radio-button value="host">主机名</el-radio-button>
            <el-radio-button value="jdbc">JDBC 连接</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 以下内联 :rules 补 prop：Element Plus 无 prop 不注册校验，红星照显但 validate() 跳过-->
        <el-form-item
          v-if="mysqlConfig.connectionType === 'jdbc'"
          label="JDBC URL"
          prop="mysqlConfig.jdbcUrl"
          :rules="[{ required: true, message: '请输入完整 JDBC URL', trigger: 'blur' }]"
        >
          <el-input
            v-model="mysqlConfig.jdbcUrl"
            :placeholder="
              'jdbc:' + (formData.type === 'postgresql' ? 'postgresql' : 'mysql') + '://host:3306/db?useSSL=false'
            "
          />
        </el-form-item>
        <el-row v-if="mysqlConfig.connectionType === 'host'" :gutter="16">
          <el-col :span="16">
            <el-form-item label="主机地址" prop="mysqlConfig.host" :rules="mysqlRules.host">
              <el-input v-model="mysqlConfig.host" placeholder="如 192.168.1.100 或 db.example.com" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="端口" prop="mysqlConfig.port" :rules="mysqlRules.port">
              <el-input-number
                v-model="mysqlConfig.port"
                :min="1"
                :max="65535"
                controls-position="right"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="数据库名" prop="mysqlConfig.database" :rules="mysqlRules.database">
          <el-input v-model="mysqlConfig.database" placeholder="要连接的数据库名称" />
        </el-form-item>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="用户名" prop="mysqlConfig.username" :rules="mysqlRules.username">
              <el-input v-model="mysqlConfig.username" placeholder="数据库用户名" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="密码" prop="mysqlConfig.password" :rules="mysqlRules.password">
              <!-- //@AI-GEN:2026-10-27 [MOD] by [GLM] ZR 等保整改：恢复密码框掩码；留 ****** 表示不修改（后端 mergeMaskedConfiguration 以库中真值回填） -->
              <el-input v-model="mysqlConfig.password" type="password" placeholder="不修改请保持 ******" />
            </el-form-item>
          </el-col>
        </el-row>

        <!-- 高级配置 -->
        <el-collapse v-model="mysqlAdvancedOpen" style="margin-top: 4px">
          <el-collapse-item title="高级配置" name="advanced">
            <!--AI-GEN:2026-10-16 [NEW] by [GLM] ZR（SSH 隧道：仅 MySQL/PostgreSQL/OpenGauss）-->
            <template v-if="formData.type !== 'doris'">
              <el-form-item label="SSH 隧道">
                <el-switch v-model="mysqlConfig.sshEnable" />
                <span style="margin-left: 10px; font-size: 12px; color: var(--ai-text-secondary)"
                  >数据库仅可通过跳板机访问时开启</span
                >
              </el-form-item>
              <template v-if="mysqlConfig.sshEnable">
                <el-row :gutter="16">
                  <el-col :span="14">
                    <el-form-item
                      label="SSH 主机"
                      prop="mysqlConfig.sshHost"
                      :rules="[{ required: true, message: 'SSH 主机必填', trigger: 'blur' }]"
                    >
                      <el-input v-model="mysqlConfig.sshHost" placeholder="跳板机地址" />
                    </el-form-item>
                  </el-col>
                  <el-col :span="10">
                    <el-form-item label="SSH 端口">
                      <el-input-number
                        v-model="mysqlConfig.sshPort"
                        :min="1"
                        :max="65535"
                        controls-position="right"
                        style="width: 100%"
                      />
                    </el-form-item>
                  </el-col>
                </el-row>
                <el-row :gutter="16">
                  <el-col :span="12">
                    <el-form-item
                      label="SSH 用户名"
                      prop="mysqlConfig.sshUsername"
                      :rules="[{ required: true, message: 'SSH 用户名必填', trigger: 'blur' }]"
                    >
                      <el-input v-model="mysqlConfig.sshUsername" placeholder="跳板机用户名" />
                    </el-form-item>
                  </el-col>
                  <el-col :span="12">
                    <el-form-item label="认证方式">
                      <el-select v-model="mysqlConfig.sshAuthType" style="width: 100%">
                        <el-option value="password" label="密码" />
                        <el-option value="key" label="SSH Key" />
                      </el-select>
                    </el-form-item>
                  </el-col>
                </el-row>
                <el-form-item v-if="mysqlConfig.sshAuthType === 'password'" label="SSH 密码">
                  <el-input v-model="mysqlConfig.sshPassword" type="password" placeholder="不修改请保持 ******" />
                </el-form-item>
                <el-form-item v-else label="SSH 私钥">
                  <el-input
                    v-model="mysqlConfig.sshPrivateKey"
                    type="textarea"
                    :rows="3"
                    placeholder="粘贴私钥内容（OpenSSH 格式）"
                  />
                </el-form-item>
              </template>
            </template>
            <el-row :gutter="16">
              <el-col :span="12">
                <el-form-item label="字符集">
                  <el-select v-model="mysqlConfig.charset" style="width: 100%">
                    <el-option label="utf8mb4" value="utf8mb4" />
                    <el-option label="utf8" value="utf8" />
                    <el-option label="latin1" value="latin1" />
                    <el-option label="gbk" value="gbk" />
                  </el-select>
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="查询超时(秒)">
                  <el-input-number
                    v-model="mysqlConfig.queryTimeout"
                    :min="5"
                    :max="300"
                    controls-position="right"
                    style="width: 100%"
                  />
                </el-form-item>
              </el-col>
            </el-row>
            <el-row :gutter="16">
              <el-col :span="8">
                <el-form-item label="初始连接数">
                  <el-input-number
                    v-model="mysqlConfig.initialPoolSize"
                    :min="1"
                    :max="50"
                    controls-position="right"
                    style="width: 100%"
                  />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item label="最小空闲">
                  <el-input-number
                    v-model="mysqlConfig.minPoolSize"
                    :min="1"
                    :max="50"
                    controls-position="right"
                    style="width: 100%"
                  />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item label="最大连接">
                  <el-input-number
                    v-model="mysqlConfig.maxPoolSize"
                    :min="1"
                    :max="200"
                    controls-position="right"
                    style="width: 100%"
                  />
                </el-form-item>
              </el-col>
            </el-row>
          </el-collapse-item>
        </el-collapse>
      </template>

      <!-- API 配置 -->
      <template v-if="formData.type === 'api'">
        <el-divider content-position="left">API 数据源配置</el-divider>
        <!--AI-GEN:2026-10-20 [NEW] by [GLM] ZR（全局接口参数：跨数据表共享的 QUERY 参数，表级同名参数优先）-->
        <div style="margin-bottom: 16px">
          <div style="font-size: 13px; font-weight: 600; margin-bottom: 6px">全局接口参数</div>
          <!-- @AI-GEN:2026-11-18 [MOD] by [GLM] ZR 固定表格高度（内部滚动）：新增/删除参数只滚动表体，弹窗整体高度不再跳动 -->
          <el-table :data="apiConfig.globals" size="small" border height="200" style="width: 100%">
            <template #empty><el-empty description="暂无全局参数" :image-size="48" /></template>
            <el-table-column label="参数名称" min-width="160">
              <template #default="{ row }"
                ><el-input v-model="row.name" size="small" :maxlength="400" placeholder="参数名"
              /></template>
            </el-table-column>
            <el-table-column label="参数值" min-width="220">
              <template #default="{ row }"><el-input v-model="row.value" size="small" placeholder="参数值" /></template>
            </el-table-column>
            <el-table-column label="操作" width="70" align="center">
              <template #default="{ $index }"
                ><el-button link type="danger" size="small" @click="apiConfig.globals.splice($index, 1)"
                  >删除</el-button></template
              >
            </el-table-column>
          </el-table>
          <el-button
            link
            type="primary"
            size="small"
            style="margin-top: 4px"
            @click="apiConfig.globals.push({ name: '', value: '' })"
          >
            <el-icon><Plus /></el-icon> 新增参数
          </el-button>
        </div>
        <!--AI-GEN:2026-11-10 [MOD] by [GLM] CHB 移除「更新调度」区块（更新频率/更新方式/起止时间/立即刷新按钮）-->
        <div v-for="(api, index) in apiConfig.apiDefinitions" :key="index" class="api-definition-card">
          <div class="api-card-header">
            <span class="api-card-title">API 定义 #{{ index + 1 }}</span>
            <span
              style="
                flex: 1;
                color: var(--ai-text-secondary);
                font-size: 12px;
                overflow: hidden;
                text-overflow: ellipsis;
                white-space: nowrap;
              "
            >
              {{ api.method }} {{ api.url }}
            </span>
            <!--AI-GEN:2026-10-20 [NEW] by [GLM] ZR（数据结构实时查看：编辑模式可用）-->
            <el-button v-if="isEdit" link type="primary" size="small" @click="handleViewStructure(index)"
              >查看数据结构</el-button>
            <el-button v-if="apiConfig.apiDefinitions.length > 1" link type="danger" @click="removeApiDef(index)">
              <el-icon><Delete /></el-icon>
            </el-button>
          </div>
          <el-form-item
            :label="'API 名称'"
            :prop="'apiConfig.apiDefinitions.' + index + '.name'"
            :rules="[{ required: true, message: '请输入API名称', trigger: 'blur' }]"
          >
            <el-input v-model="api.name" placeholder="如：用户列表接口" maxlength="128" />
          </el-form-item>
          <el-row :gutter="16">
            <el-col :span="18">
              <el-form-item
                :label="'请求URL'"
                :prop="'apiConfig.apiDefinitions.' + index + '.url'"
                :rules="[{ required: true, message: '请输入URL', trigger: 'blur' }]"
              >
                <el-input v-model="api.url" placeholder="https://api.example.com/data" maxlength="512" />
              </el-form-item>
            </el-col>
            <el-col :span="6">
              <el-form-item label="请求方法">
                <el-select v-model="api.method" style="width: 100%">
                  <el-option label="GET" value="GET" />
                  <el-option label="POST" value="POST" />
                  <el-option label="PUT" value="PUT" />
                  <el-option label="DELETE" value="DELETE" />
                  <el-option label="PATCH" value="PATCH" />
                </el-select>
              </el-form-item>
            </el-col>
          </el-row>
          <el-form-item label="数据路径 (JsonPath)">
            <el-input v-model="api.dataPath" placeholder="如 $.data.records 或 $.result" />
          </el-form-item>
          <!--AI-GEN:2026-10-20 [MOD] by [GLM] ZR（请求头/查询参数改键值行编辑，Key 上限 400）-->
          <el-form-item label="请求头 (Header)">
            <div style="width: 100%">
              <div v-for="(h, hi) in api.headerRows" :key="hi" style="display: flex; gap: 4px; margin-bottom: 4px">
                <el-input v-model="h.key" size="small" :maxlength="400" placeholder="Key" style="flex: 1" />
                <el-input v-model="h.value" size="small" placeholder="Value" style="flex: 1" />
                <el-button link type="danger" size="small" @click="api.headerRows.splice(hi, 1)">删除</el-button>
              </div>
              <el-button link type="primary" size="small" @click="api.headerRows.push({ key: '', value: '' })">
                <el-icon><Plus /></el-icon> 添加 Header
              </el-button>
            </div>
          </el-form-item>
          <el-form-item label="QUERY 参数">
            <div style="width: 100%">
              <div v-for="(q, qi) in api.paramRows" :key="qi" style="display: flex; gap: 4px; margin-bottom: 4px">
                <el-input v-model="q.key" size="small" :maxlength="400" placeholder="Key" style="flex: 1" />
                <el-input
                  v-model="q.value"
                  size="small"
                  placeholder="Value（支持 ${pageToken} / ${pageSize}）"
                  style="flex: 1"
                />
                <el-button link type="danger" size="small" @click="api.paramRows.splice(qi, 1)">删除</el-button>
              </div>
              <el-button link type="primary" size="small" @click="api.paramRows.push({ key: '', value: '' })">
                <el-icon><Plus /></el-icon> 添加参数
              </el-button>
            </div>
          </el-form-item>
          <!--AI-GEN:2026-10-20 [NEW] by [GLM] ZR（请求体五格式切换）-->
          <el-form-item v-if="api.method !== 'GET'" label="请求体格式">
            <el-radio-group v-model="api.bodyType">
              <el-radio-button value="json">JSON</el-radio-button>
              <el-radio-button value="form-data">form-data</el-radio-button>
              <el-radio-button value="x-www-form-urlencoded">x-www-form-urlencoded</el-radio-button>
              <el-radio-button value="xml">XML</el-radio-button>
              <el-radio-button value="raw">raw</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item v-if="api.method !== 'GET'" label="请求体 (Body)">
            <el-input v-model="api.body" type="textarea" :rows="3" placeholder="按所选格式填写请求体" />
          </el-form-item>
          <!--AI-GEN:2026-10-20 [NEW] by [GLM] ZR（认证配置）-->
          <el-form-item label="认证方式">
            <el-select v-model="api.authType" style="width: 100%">
              <el-option label="无认证" value="none" />
              <el-option label="API Key" value="apiKey" />
              <el-option label="Bearer Token" value="bearer" />
              <el-option label="Basic Auth" value="basic" />
              <el-option label="OAuth2 (客户端凭证)" value="oauth2" />
            </el-select>
          </el-form-item>
          <template v-if="api.authType === 'apiKey'">
            <el-row :gutter="16">
              <el-col :span="8">
                <el-form-item label="Key 名称">
                  <el-input v-model="api.authKeyName" placeholder="如 X-API-Key" />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item label="位置">
                  <el-select v-model="api.authKeyLocation" style="width: 100%">
                    <el-option label="Header" value="header" />
                    <el-option label="Query" value="query" />
                  </el-select>
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item label="Key 值">
                  <el-input v-model="api.authKeyValue" placeholder="API Key 值" show-password />
                </el-form-item>
              </el-col>
            </el-row>
          </template>
          <el-form-item v-if="api.authType === 'bearer'" label="Token">
            <el-input v-model="api.authKeyValue" placeholder="Bearer Token 值" show-password />
          </el-form-item>
          <template v-if="api.authType === 'basic'">
            <el-row :gutter="16">
              <el-col :span="12">
                <el-form-item label="用户名">
                  <el-input v-model="api.authUsername" placeholder="Basic 用户名" />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <!-- @AI-GEN:2026-11-15 [FIX] by [GLM] CHB Basic 密码明文输入改 show-password 掩码 -->
                <el-form-item label="密码">
                  <el-input v-model="api.authPassword" placeholder="Basic 密码（配置加密存储）" show-password />
                </el-form-item>
              </el-col>
            </el-row>
          </template>
          <template v-if="api.authType === 'oauth2'">
            <el-row :gutter="16">
              <el-col :span="16">
                <el-form-item label="Token URL">
                  <el-input v-model="api.oauthTokenUrl" placeholder="https://auth.example.com/oauth/token" />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item label="Client ID">
                  <el-input v-model="api.oauthClientId" placeholder="Client ID" />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <!-- @AI-GEN:2026-11-15 [FIX] by [GLM] CHB OAuth2 Client Secret 明文输入改 show-password 掩码 -->
                <el-form-item label="Client Secret">
                  <el-input v-model="api.oauthClientSecret" placeholder="Client Secret（配置加密存储）" show-password />
                </el-form-item>
              </el-col>
            </el-row>
          </template>
          <!--AI-GEN:2026-10-20 [NEW] by [GLM] ZR（游标分页）-->
          <el-form-item label="游标分页">
            <el-switch v-model="api.paginationMode" active-value="cursor" inactive-value="none" />
            <span style="margin-left: 10px; font-size: 12px; color: var(--ai-text-secondary)"
              >开启后自动循环拉取全量数据</span
            >
          </el-form-item>
          <template v-if="api.paginationMode === 'cursor'">
            <el-row :gutter="16">
              <el-col :span="8">
                <el-form-item label="每页条数">
                  <el-input-number
                    v-model="api.pageSize"
                    :min="10"
                    :max="1000"
                    controls-position="right"
                    style="width: 100%"
                  />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item label="Token 参数名">
                  <el-input v-model="api.pageTokenParam" placeholder="pageToken" />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item label="每页参数名">
                  <el-input v-model="api.pageSizeParam" placeholder="pageSize" />
                </el-form-item>
              </el-col>
            </el-row>
            <el-form-item label="响应 Token 路径">
              <el-input v-model="api.responseTokenPath" placeholder="如 $.nextPageToken（为空则停止翻页）" />
            </el-form-item>
          </template>
          <el-form-item label="超时(秒)">
            <el-input-number
              v-model="api.apiQueryTimeout"
              :min="5"
              :max="120"
              controls-position="right"
              style="width: 160px"
            />
          </el-form-item>
          <!--AI-GEN:2026-10-20 [NEW] by [GLM] ZR（字段映射：重命名/类型/字段长度/主键标记，对齐飞书 5.3 数据结构映射）-->
          <el-divider content-position="left">字段映射（提取数据，留空则从响应自动推断）</el-divider>
          <el-table :data="api.fields" size="small" border max-height="260">
            <template #empty><el-empty description="暂无字段映射" :image-size="48" /></template>
            <el-table-column label="字段名" min-width="130">
              <template #default="{ row }"
                ><el-input v-model="row.name" size="small" placeholder="API 原始字段名"
              /></template>
            </el-table-column>
            <el-table-column label="显示名" min-width="120">
              <template #default="{ row }"
                ><el-input v-model="row.originName" size="small" placeholder="业务显示名（可选）"
              /></template>
            </el-table-column>
            <el-table-column label="类型" width="120">
              <template #default="{ row }">
                <el-select v-model="row.type" size="small">
                  <el-option value="varchar" label="文本" />
                  <el-option value="bigint" label="整数" />
                  <el-option value="double" label="数值" />
                  <el-option value="datetime" label="时间" />
                  <el-option value="text" label="长文本" />
                </el-select>
              </template>
            </el-table-column>
            <el-table-column label="长度" width="130">
              <template #default="{ row }">
                <el-input-number
                  v-model="row.length"
                  :min="0"
                  :max="65535"
                  size="small"
                  controls-position="right"
                  style="width: 110px"
                  placeholder="不限"
                />
              </template>
            </el-table-column>
            <el-table-column label="主键" width="70" align="center">
              <template #default="{ row }"><el-switch v-model="row.primaryKey" size="small" /></template>
            </el-table-column>
            <el-table-column label="操作" width="60" align="center">
              <template #default="{ $index }">
                <el-button link type="danger" size="small" @click="api.fields.splice($index, 1)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-button
            link
            type="primary"
            size="small"
            @click="api.fields.push({ name: '', originName: '', type: 'varchar', length: null, primaryKey: false })"
            style="margin-top: 4px"
          >
            <el-icon><Plus /></el-icon> 添加字段
          </el-button>
        </div>
        <el-button type="primary" plain @click="addApiDef" style="margin-top: 8px; width: 100%">
          <el-icon><Plus /></el-icon> 添加 API 定义
        </el-button>
        <!--AI-GEN:2026-10-20 [NEW] by [GLM] ZR（测试链接：逐表验证全部 API 定义连通性；依赖已保存的 id，仅编辑模式显示）-->
        <el-button
          v-if="isEdit"
          type="success"
          plain
          @click="handleTestAllLink"
          :loading="testAllLoading"
          style="margin-top: 8px; width: 100%"
        >
          <el-icon><Connection /></el-icon> 测试链接（逐表验证）
        </el-button>
      </template>
    </el-form>

    <!--AI-GEN:2026-10-20 [NEW] by [GLM] ZR（JSON 结构查看弹窗）-->
    <el-dialog
      v-model="structureDialogVisible"
      :title="`数据结构 - ${structureApiName}`"
      width="720px"
      destroy-on-close
      append-to-body
    >
      <div v-loading="structureLoading" style="max-height: 480px; overflow: auto">
        <pre
          v-if="structureJson"
          style="margin: 0; font-size: 12px; line-height: 1.5; white-space: pre-wrap; word-break: break-all"
          >{{ structureJson }}</pre>
        <el-empty v-else-if="!structureLoading" description="暂无数据" />
      </div>
    </el-dialog>

    <!--AI-GEN:2026-10-20 [NEW] by [GLM] ZR（批量测试结果弹窗）-->
    <el-dialog v-model="testAllDialogVisible" title="测试链接结果" width="640px" destroy-on-close append-to-body>
      <el-table :data="testAllResults" size="small" border>
        <el-table-column prop="name" label="数据表" min-width="140" show-overflow-tooltip />
        <el-table-column label="结果" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.success ? 'success' : 'danger'">{{ row.success ? '成功' : '失败' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="message" label="详情" min-width="200" show-overflow-tooltip />
      </el-table>
    </el-dialog>

    <template #footer>
      <div class="dialog-footer">
        <el-button @click="handleTestConnection" :loading="testLoading" type="success" plain>
          <el-icon><Connection /></el-icon> 测试连接
        </el-button>
        <div class="dialog-footer-right">
          <el-button @click="visible = false">取消</el-button>
          <!--AI-GEN:2026-10-16 [NEW] by [GLM] ZR（保存前强制通过测试连接）-->
          <el-tooltip :disabled="testPassed" content="请先通过「测试连接」后再保存" placement="top">
            <span>
              <el-button
                type="primary"
                :loading="submitLoading"
                :disabled="!testPassed && isDbType"
                @click="handleSubmit"
                >确定</el-button>
            </span>
          </el-tooltip>
        </div>
      </div>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref, reactive, computed, watch } from 'vue';
import { Coin, Link, Delete, Plus, Connection } from '@element-plus/icons-vue';
import { ElMessage } from 'element-plus';
import { validateDatasource, createDatasource, updateDatasource, apiTestAll, apiStructure } from '@/api/warehouse';

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  isEdit: { type: Boolean, default: false },
  isCopy: { type: Boolean, default: false },
  editData: { type: Object, default: null }
});

const emit = defineEmits(['update:modelValue', 'success']);

const visible = ref(false);
const formRef = ref(null);
const submitLoading = ref(false);
const testLoading = ref(false);

// 表单数据
const formData = reactive({
  name: '',
  description: '',
  type: 'mysql'
});

// MySQL 配置（含高级参数）
const mysqlConfig = reactive({
  host: '',
  port: 3306,
  database: '',
  username: '',
  password: '',
  charset: 'utf8mb4',
  initialPoolSize: 5,
  minPoolSize: 5,
  maxPoolSize: 50,
  queryTimeout: 30,
  //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR（连接方式 + SSH 隧道）
  connectionType: 'host',
  jdbcUrl: '',
  sshEnable: false,
  sshHost: '',
  sshPort: 22,
  sshUsername: '',
  sshAuthType: 'password',
  sshPassword: '',
  sshPrivateKey: ''
});
const mysqlAdvancedOpen = ref([]);
//@AI-GEN:2026-10-16 [NEW] by [GLM] ZR（保存前强制测试连接：测试通过才允许保存，配置变更即重置）
const testPassed = ref(false);
const isDbType = computed(() => ['mysql', 'postgresql', 'opengauss', 'doris'].includes(formData.type));
watch(
  [
    () => mysqlConfig.host,
    () => mysqlConfig.port,
    () => mysqlConfig.database,
    () => mysqlConfig.username,
    () => mysqlConfig.password,
    () => mysqlConfig.jdbcUrl,
    () => mysqlConfig.sshEnable,
    () => mysqlConfig.sshHost,
    () => mysqlConfig.sshPort,
    () => mysqlConfig.sshUsername,
    () => mysqlConfig.sshAuthType,
    () => mysqlConfig.sshPassword,
    () => mysqlConfig.sshPrivateKey
  ],
  () => {
    testPassed.value = false;
  }
);

// API 配置
//@AI-GEN:2026-10-20 [MOD] by [GLM] ZR（增加全局接口参数 globals；2026-11-10 更新调度 apiSchedule 随区块移除）
const apiConfig = reactive({
  globals: [],
  apiDefinitions: [createEmptyApiDef()]
});

// @AI-GEN:2026-11-18 [FIX] by [GLM] ZR 表单模型挂载配置对象：el-form 校验按 prop 路径在 :model(formData) 上取值，
// mysqlConfig/apiConfig 原为独立 reactive，formData.mysqlConfig 恒 undefined；2026-11-11 给内联 rules 补 prop 后，
// 连接配置必填项（主机/端口/库名/用户名/密码）即使已填也永远报"请输入…"，编辑/复制后测试连接直接被拦。
formData.mysqlConfig = mysqlConfig;
formData.apiConfig = apiConfig;

function createEmptyApiDef() {
  return {
    name: '',
    url: '',
    method: 'GET',
    //@AI-GEN:2026-10-20 [MOD] by [GLM] ZR（请求头/查询参数改键值行编辑）
    headerRows: [],
    paramRows: [],
    body: '',
    bodyType: 'json',
    dataPath: '$.data',
    apiQueryTimeout: 30,
    //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR（认证/分页配置）
    authType: 'none',
    authKeyName: '',
    authKeyLocation: 'header',
    authKeyValue: '',
    authUsername: '',
    authPassword: '',
    oauthTokenUrl: '',
    oauthClientId: '',
    oauthClientSecret: '',
    paginationMode: 'none',
    pageSize: 100,
    pageTokenParam: 'pageToken',
    pageSizeParam: 'pageSize',
    responseTokenPath: '',
    //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR（字段映射）
    fields: []
  };
}

// 表单校验规则
const formRules = {
  name: [
    { required: true, message: '请输入数据源名称', trigger: 'blur' },
    { max: 100, message: '名称长度不能超过100个字符（数据库 varchar(100)）', trigger: 'blur' } //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB 128→100 对齐 DDL
  ],
  type: [{ required: true, message: '请选择数据源类型', trigger: 'change' }]
};

const mysqlRules = {
  host: [{ required: true, message: '请输入主机地址', trigger: 'blur' }],
  port: [{ required: true, message: '请输入端口', trigger: 'blur' }],
  database: [{ required: true, message: '请输入数据库名', trigger: 'blur' }],
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
};

// 监听 modelValue 变化
watch(
  () => props.modelValue,
  val => {
    visible.value = val;
    if (val && props.isEdit && props.editData) {
      fillForm(props.editData);
      // 编辑模式初始视为已通过，改动连接配置即重置 //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
      testPassed.value = true;
    } else if (val && props.isCopy && props.editData) {
      fillForm(props.editData);
      testPassed.value = false;
    } else if (val && !props.isEdit) {
      resetForm();
    }
  }
);

watch(visible, val => {
  emit('update:modelValue', val);
});

// 获取数据源显示名称
function getDsDisplayName() {
  if (formData.type === 'postgresql') return 'PostgreSQL';
  if (formData.type === 'opengauss') return 'OpenGauss';
  if (formData.type === 'doris') return 'Doris';
  return 'MySQL';
}

//@AI-GEN:2026-10-20 [NEW] by [GLM] ZR（键值节点转行编辑：兼容对象/数组/JSON 字符串）
function toKeyValueRows(node) {
  if (!node) return [];
  let parsed = node;
  if (typeof node === 'string') {
    try {
      parsed = JSON.parse(node);
    } catch {
      return [];
    }
  }
  if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
    return Object.entries(parsed).map(([key, value]) => ({ key, value: String(value) }));
  }
  if (Array.isArray(parsed)) {
    return parsed.map(item => ({ key: item?.key ?? item?.name ?? '', value: item?.value ?? '' }));
  }
  return [];
}

//@AI-GEN:2026-10-20 [NEW] by [GLM] ZR（行编辑转键值对象，空 Key 行丢弃；无行返回 null 不序列化）
function rowsToObject(rows) {
  const obj = {};
  for (const r of rows || []) {
    if (r.key && r.key.trim()) obj[r.key.trim()] = r.value ?? '';
  }
  return Object.keys(obj).length ? obj : null;
}

// 填充编辑数据
function fillForm(data) {
  formData.name = data.name || '';
  formData.description = data.description || '';
  formData.type = data.type || 'mysql';

  try {
    const config = typeof data.configuration === 'string' ? JSON.parse(data.configuration) : data.configuration;
    if (
      formData.type === 'mysql' ||
      formData.type === 'postgresql' ||
      formData.type === 'opengauss' ||
      formData.type === 'doris'
    ) {
      mysqlConfig.host = config.host || '';
      // 数据源默认端口映射（原嵌套三元提取，Sonar S3358）
      const DEFAULT_JDBC_PORTS = { mysql: 3306, doris: 9030 };
      mysqlConfig.port = config.port || DEFAULT_JDBC_PORTS[formData.type] || 5432;
      mysqlConfig.database = config.database || '';
      mysqlConfig.username = config.username || '';
      mysqlConfig.password = config.password || '';
      //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR（连接方式/SSH 隧道回显）
      mysqlConfig.connectionType = config.connectionType || 'host';
      mysqlConfig.jdbcUrl = config.jdbcUrl || '';
      const ssh = config.ssh || {};
      mysqlConfig.sshEnable = !!ssh.enable;
      mysqlConfig.sshHost = ssh.host || '';
      mysqlConfig.sshPort = ssh.port || 22;
      mysqlConfig.sshUsername = ssh.username || '';
      mysqlConfig.sshAuthType = ssh.authType || 'password';
      mysqlConfig.sshPassword = ssh.password || '';
      mysqlConfig.sshPrivateKey = ssh.privateKey || '';
      if (formData.type === 'mysql') {
        mysqlConfig.charset = config.charset || 'utf8mb4';
        mysqlConfig.initialPoolSize = config.initialPoolSize || 5;
        mysqlConfig.minPoolSize = config.minPoolSize || 5;
        mysqlConfig.maxPoolSize = config.maxPoolSize || 50;
        mysqlConfig.queryTimeout = config.queryTimeout || 30;
      } else if (formData.type === 'postgresql' || formData.type === 'opengauss') {
        // PostgreSQL 默认端口 5432
        mysqlConfig.port = config.port || 5432;
      }
      mysqlConfig.initialPoolSize = config.initialPoolSize || 5;
      mysqlConfig.minPoolSize = config.minPoolSize || 5;
      mysqlConfig.maxPoolSize = config.maxPoolSize || 50;
      mysqlConfig.queryTimeout = config.queryTimeout || 30;
    } else if (formData.type === 'api') {
      //@AI-GEN:2026-10-20 [MOD] by [GLM] ZR（全局参数/键值行/调度回显）
      apiConfig.globals = (config.globalParams || []).map(g => ({ name: g.name || '', value: g.value ?? '' }));
      const defs = config.apiDefinitions || [];
      apiConfig.apiDefinitions = defs.map(d => ({
        name: d.name || '',
        url: d.url || '',
        method: d.method || 'GET',
        headerRows: toKeyValueRows(d.headers),
        paramRows: toKeyValueRows(d.params ?? d.queryParams),
        body: d.body || '',
        bodyType: d.bodyType || 'json',
        dataPath: d.dataPath || '$.data',
        apiQueryTimeout: d.apiQueryTimeout || 30,
        //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR（认证/分页回显）
        authType: d.auth?.type || 'none',
        authKeyName: d.auth?.keyName || '',
        authKeyLocation: d.auth?.keyLocation || 'header',
        authKeyValue: d.auth?.keyValue || '',
        authUsername: d.auth?.username || '',
        authPassword: d.auth?.password || '',
        oauthTokenUrl: d.auth?.tokenUrl || '',
        oauthClientId: d.auth?.clientId || '',
        oauthClientSecret: d.auth?.clientSecret || '',
        paginationMode: d.pagination?.mode || 'none',
        pageSize: d.pagination?.pageSize || 100,
        pageTokenParam: d.pagination?.pageTokenParam || 'pageToken',
        pageSizeParam: d.pagination?.pageSizeParam || 'pageSize',
        responseTokenPath: d.pagination?.responseTokenPath || '',
        //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR（字段映射回显）
        fields: (d.fields || []).map(f => ({
          name: f.name || '',
          originName: f.originName || '',
          type: f.type || 'varchar',
          length: f.length ?? null,
          primaryKey: !!f.primaryKey
        }))
      }));
      if (apiConfig.apiDefinitions.length === 0) {
        apiConfig.apiDefinitions = [createEmptyApiDef()];
      }
    }
  } catch (e) {
    console.error('Failed to parse configuration', e);
  }
}

// 重置表单
function resetForm() {
  formData.name = '';
  formData.description = '';
  formData.type = 'mysql';
  mysqlConfig.host = '';
  mysqlConfig.port = 3306;
  mysqlConfig.database = '';
  mysqlConfig.username = '';
  mysqlConfig.password = '';
  mysqlConfig.charset = 'utf8mb4';
  mysqlConfig.initialPoolSize = 5;
  mysqlConfig.minPoolSize = 5;
  mysqlConfig.maxPoolSize = 50;
  mysqlConfig.queryTimeout = 30;
  //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
  mysqlConfig.connectionType = 'host';
  mysqlConfig.jdbcUrl = '';
  mysqlConfig.sshEnable = false;
  mysqlConfig.sshHost = '';
  mysqlConfig.sshPort = 22;
  mysqlConfig.sshUsername = '';
  mysqlConfig.sshAuthType = 'password';
  mysqlConfig.sshPassword = '';
  mysqlConfig.sshPrivateKey = '';
  testPassed.value = false;
  mysqlAdvancedOpen.value = [];
  apiConfig.globals = [];
  apiConfig.apiDefinitions = [createEmptyApiDef()];
  formRef.value?.resetFields();
}

// 类型切换
function handleTypeChange() {
  if (formData.type === 'doris') {
    mysqlConfig.host = 'doris-fe';
    mysqlConfig.port = 9030;
    mysqlConfig.database = 'datahub';
    mysqlConfig.username = 'root';
    mysqlConfig.password = '';
  } else if (formData.type === 'postgresql' || formData.type === 'opengauss') {
    // 使用本地测试容器
    mysqlConfig.host = 'postgres-test';
    mysqlConfig.port = 5432;
    mysqlConfig.database = 'testdb';
    mysqlConfig.username = 'testuser';
    mysqlConfig.password = 'test123';
  } else if (formData.type === 'mysql') {
    mysqlConfig.host = '';
    mysqlConfig.port = 3306;
    mysqlConfig.database = '';
    mysqlConfig.username = '';
    mysqlConfig.password = '';
  }
}

// API 定义操作
function addApiDef() {
  apiConfig.apiDefinitions.push(createEmptyApiDef());
}

function removeApiDef(index) {
  apiConfig.apiDefinitions.splice(index, 1);
}

// 构建 configuration JSON
//@AI-GEN:2026-11-18 [FIX] Sonar S3776 buildConfiguration 认知复杂度超限：SSH/连接方式序列化拆 buildSshConfig、API 认证/分页拆 buildApiAuth/buildApiPagination（行为不变）
function buildSshConfig() {
  return {
    enable: true,
    host: mysqlConfig.sshHost,
    port: mysqlConfig.sshPort,
    username: mysqlConfig.sshUsername,
    authType: mysqlConfig.sshAuthType
  };
}

function buildApiAuth(api) {
  if (!(api.authType && api.authType !== 'none')) return null;
  return {
    type: api.authType,
    keyName: api.authKeyName || '',
    keyLocation: api.authKeyLocation || 'header',
    keyValue: api.authKeyValue || '',
    username: api.authUsername || '',
    password: api.authPassword || '',
    tokenUrl: api.oauthTokenUrl || '',
    clientId: api.oauthClientId || '',
    clientSecret: api.oauthClientSecret || ''
  };
}

function buildApiPagination(api) {
  if (!(api.paginationMode && api.paginationMode !== 'none')) return null;
  return {
    mode: api.paginationMode,
    pageSize: api.pageSize || 100,
    pageTokenParam: api.pageTokenParam || 'pageToken',
    pageSizeParam: api.pageSizeParam || 'pageSize',
    responseTokenPath: api.responseTokenPath || ''
  };
}

function buildConfiguration() {
  //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 数据库/API 两分支提取
  if (isDbDatasourceType()) {
    return buildDbConfiguration();
  }
  return buildApiConfiguration();
}

/** 是否关系型数据库类数据源（走 mysqlConfig 配置结构） */
function isDbDatasourceType() {
  return (
    formData.type === 'mysql' ||
    formData.type === 'postgresql' ||
    formData.type === 'opengauss' ||
    formData.type === 'doris'
  );
}

/** 关系型数据库类数据源配置序列化（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 提取，行为不变） */
function buildDbConfiguration() {
  const config = {
      host: mysqlConfig.host,
      port: mysqlConfig.port,
      database: mysqlConfig.database,
      username: mysqlConfig.username,
      password: mysqlConfig.password,
      initialPoolSize: mysqlConfig.initialPoolSize,
      minPoolSize: mysqlConfig.minPoolSize,
      maxPoolSize: mysqlConfig.maxPoolSize,
      queryTimeout: mysqlConfig.queryTimeout
    };
    if (formData.type === 'mysql') {
      config.charset = mysqlConfig.charset;
    }
    //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR（连接方式 + SSH 隧道序列化）
    if (formData.type !== 'doris') {
      config.connectionType = mysqlConfig.connectionType;
      if (mysqlConfig.connectionType === 'jdbc') {
        config.jdbcUrl = mysqlConfig.jdbcUrl;
      }
      if (mysqlConfig.sshEnable) {
        config.ssh = buildSshConfig();
        if (mysqlConfig.sshAuthType === 'password') {
          config.ssh.password = mysqlConfig.sshPassword;
        } else {
          config.ssh.privateKey = mysqlConfig.sshPrivateKey;
        }
      }
    }
    return JSON.stringify(config);
}

/** API 类数据源配置序列化（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 提取，行为不变） */
function buildApiConfiguration() {
  const definitions = apiConfig.apiDefinitions.map(api => {
    const def = {
      name: api.name,
      url: api.url,
      method: api.method,
      dataPath: api.dataPath,
      apiQueryTimeout: api.apiQueryTimeout,
      //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR（请求体格式/认证/分页）
      bodyType: api.bodyType || 'json',
      auth: buildApiAuth(api),
      pagination: buildApiPagination(api)
    };
    if (api.method === 'POST' && api.body) {
      def.body = api.body;
    }
    //@AI-GEN:2026-10-20 [MOD] by [GLM] ZR（键值行 → 对象序列化）
    const headerObj = rowsToObject(api.headerRows);
    if (headerObj) def.headers = headerObj;
    const paramObj = rowsToObject(api.paramRows);
    if (paramObj) def.params = paramObj;
    //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR（字段映射序列化：仅保留已填字段名的行）
    const mappedFields = (api.fields || [])
      .filter(f => f.name && f.name.trim())
      .map(f => {
        const item = { name: f.name.trim(), type: f.type || 'varchar' };
        if (f.originName && f.originName.trim()) item.originName = f.originName.trim();
        if (f.length && f.length > 0) item.length = f.length;
        if (f.primaryKey) item.primaryKey = true;
        return item;
      });
    if (mappedFields.length > 0) {
      def.fields = mappedFields;
    }
    return def;
  });
  //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR（全局接口参数序列化）
  const globalParams = (apiConfig.globals || [])
    .filter(g => g.name && g.name.trim())
    .map(g => ({ name: g.name.trim(), value: g.value ?? '' }));
  const configOut = { apiDefinitions: definitions };
  if (globalParams.length > 0) configOut.globalParams = globalParams;
  //@AI-GEN:2026-11-10 [MOD] by [GLM] CHB 更新调度序列化已随 UI 区块移除（存量配置中的 schedule 节点原样保留于库）
  return JSON.stringify(configOut);
}

// 构建提交数据
function buildSubmitData() {
  const data = {
    name: formData.name,
    description: formData.description,
    type: formData.type,
    configuration: buildConfiguration()
  };
  // 编辑模式传入 id，后端用于还原脱敏密码
  if (props.isEdit && props.editData?.id) {
    data.id = props.editData.id;
  }
  return data;
}

// 测试连接
async function handleTestConnection() {
  try {
    await formRef.value.validate();
  } catch {
    return;
  }
  testLoading.value = true;
  try {
    const data = buildSubmitData();
    const res = await validateDatasource(data);
    const result = res.data;
    if (result && result.success) {
      testPassed.value = true;
      ElMessage.success(`连接成功${result.version ? '，版本: ' + result.version : ''}`);
    } else {
      testPassed.value = false;
      ElMessage.error(result?.message || '连接失败');
    }
  } catch (e) {
    ElMessage.error('连接测试失败: ' + (e?.message || '未知错误'));
  } finally {
    testLoading.value = false;
  }
}

// ──AI-GEN:2026-10-20 [NEW] by [GLM] ZR（数据结构查看 + 逐表批量测试）──
const structureDialogVisible = ref(false);
const structureLoading = ref(false);
const structureJson = ref('');
const structureApiName = ref('');
const testAllLoading = ref(false);
const testAllDialogVisible = ref(false);
const testAllResults = ref([]);

async function handleViewStructure(index) {
  if (!props.isEdit || !props.editData?.id) {
    ElMessage.warning('请先保存数据源后再查看数据结构');
    return;
  }
  structureApiName.value = apiConfig.apiDefinitions[index]?.name || `API 定义 #${index + 1}`;
  structureDialogVisible.value = true;
  structureLoading.value = true;
  structureJson.value = '';
  try {
    const res = await apiStructure(props.editData.id, index);
    const raw = res.data || '';
    try {
      structureJson.value = JSON.stringify(JSON.parse(raw), null, 2);
    } catch {
      structureJson.value = raw;
    }
  } catch (e) {
    ElMessage.error('获取数据结构失败: ' + (e?.message || '未知错误'));
    structureDialogVisible.value = false;
  } finally {
    structureLoading.value = false;
  }
}

async function handleTestAllLink() {
  if (!props.isEdit || !props.editData?.id) {
    ElMessage.warning('请先保存数据源后再逐表测试；未保存时可使用底部「测试连接」验证首个 API');
    return;
  }
  testAllLoading.value = true;
  try {
    const res = await apiTestAll(props.editData.id);
    testAllResults.value = res.data || [];
    testAllDialogVisible.value = true;
  } catch (e) {
    ElMessage.error('批量测试失败: ' + (e?.message || '未知错误'));
  } finally {
    testAllLoading.value = false;
  }
}

// 提交
async function handleSubmit() {
  try {
    await formRef.value.validate();
  } catch {
    return;
  }
  submitLoading.value = true;
  try {
    const data = buildSubmitData();
    if (props.isEdit && props.editData?.id) {
      await updateDatasource(props.editData.id, data);
      ElMessage.success('更新成功');
    } else {
      await createDatasource(data);
      ElMessage.success('创建成功');
    }
    visible.value = false;
    emit('success');
  } catch (e) {
    ElMessage.error(e?.message || '提交失败');
  } finally {
    submitLoading.value = false;
  }
}

// 关闭回调
function handleClosed() {
  resetForm();
}
</script>

<style scoped>
.api-definition-card {
  border: 1px solid var(--ai-border-light);
  border-radius: 8px;
  padding: 16px;
  margin-bottom: 12px;
  background: #fafafa;
}

.api-card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

.api-card-title {
  font-weight: 600;
  font-size: 14px;
  color: var(--ai-text-primary);
}

.dialog-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
}

.dialog-footer-right {
  display: flex;
  gap: 8px;
}

/* 增大密码眼睛图标点击区域 */
:deep(.el-input__suffix .el-icon) {
  cursor: pointer;
  padding: 4px;
  font-size: 16px;
}
</style>

<!-- @AI-GEN:2026-11-18 [NEW] by [GLM] ZR 弹窗固定高度（非 scoped：el-dialog teleport 后不带组件 scope-id，
     scoped 里的 .datasource-form-dialog 选择器匹配不到）。头部/底部固定，内容区内部滚动，窗口不出屏。 -->
<style>
.datasource-form-dialog {
  display: flex;
  flex-direction: column;
  max-height: calc(100vh - 90px);
}
.datasource-form-dialog .el-dialog__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}
/* 遮罩层不再产生整页滚动条：弹窗已限高，内容滚动交给 .el-dialog__body */
.datasource-form-dialog-overlay .el-overlay-dialog {
  overflow: hidden;
}
</style>
