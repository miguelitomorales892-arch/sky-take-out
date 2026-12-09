<div align="center">

![Sky Take Out，苍穹外卖项目封面](docs/readme/cover.svg)

# 苍穹外卖

**面向单门店的外卖点餐与运营管理后端**

小程序浏览菜单、下单和催单，商家接单、配送并查看运营数据。

![Java 21](docs/readme/java.svg)
![Spring Boot 4.0.9](docs/readme/spring-boot.svg)
![Maven 多模块](docs/readme/maven.svg)
![MyBatis Starter 4.0.1](docs/readme/mybatis.svg)<br>
![MySQL 8.0](docs/readme/mysql.svg)
![Redis 缓存](docs/readme/redis.svg)
![OpenAPI 3](docs/readme/openapi.svg)
![WebSocket 推送](docs/readme/websocket.svg)

[项目功能](#项目功能) · [快速开始](#快速开始) · [下单与履约](#下单与履约) · [接口索引](#接口索引)

[统计口径](#统计口径) · [项目结构](#项目结构) · [测试与排查](#测试与排查)

</div>

---

## 项目功能

| 业务模块 | 已实现功能 |
| --- | --- |
| 员工与店铺 | 管理端登录、员工新增与编辑、账号启停、查询和切换店铺营业状态 |
| 菜单维护 | 管理菜品与套餐分类、菜品口味和图片、套餐内菜品、上下架状态 |
| 小程序点餐 | 微信登录、浏览分类和在售商品、按口味加购、管理地址簿及默认地址 |
| 用户订单 | 下单前校验配送范围、查看订单历史与详情、取消订单、再来一单、催单 |
| 商家履约 | 分页搜索订单、接单或拒单、开始派送、确认完成。通过 WebSocket 接收来单与催单 |
| 运营数据 | 工作台展示当天营业数据与订单、菜品、套餐概览。按日期查询营业额、用户、订单和销量 Top 10，支持下载 Excel 报表 |

[![系统架构图。微信小程序和商家管理端向 sky-server 发起 REST 请求，服务向商家推送来单与催单，并连接 MySQL、Redis 及外部服务。](docs/readme/architecture.svg)](docs/readme/architecture.svg)

## 快速开始

### 1. 准备依赖

| 依赖 | 用途 |
| --- | --- |
| JDK 21、Maven 3.9.x | 构建并运行后端。用 `mvn -version` 确认 Maven 使用 JDK 21 |
| MySQL 8.0 | 保存员工、菜单、用户、购物车和订单等业务数据，默认连接 `localhost:3306/sky_take_out` |
| Redis | 保存营业状态和菜单缓存，默认连接 `127.0.0.1:6379` 的 0 号库 |

> [!IMPORTANT]
> 当前仓库提供后端服务。数据库初始化 SQL、管理端页面与微信小程序工程需要单独准备。可使用 Swagger UI 独立调用后端接口。

先启动 MySQL 和 Redis，在 MySQL 客户端创建项目数据库。

```sql
CREATE DATABASE IF NOT EXISTS sky_take_out CHARACTER SET utf8mb4;
```

向 `sky_take_out` 导入与 [Mapper](sky-server/src/main/resources/mapper) 匹配的初始化 SQL。登录管理端需要一条已启用的员工记录。完整下单流程还需要至少一条在售菜品或套餐，由登录用户创建收货地址。

### 2. 配置本地连接

项目默认启用 `dev`，内置配置见 [application.yml](sky-server/src/main/resources/application.yml) 和 [application-dev.yml](sky-server/src/main/resources/application-dev.yml)。从仓库根目录启动时，可以在该目录下创建本地文件 `config/application-dev.yml`，覆盖所需配置。

```yaml
sky:
  datasource:
    host: 127.0.0.1
    port: 3306
    database: sky_take_out
    username: your_mysql_user
    password: "${SKY_DATASOURCE_PASSWORD}"
  redis:
    host: 127.0.0.1
    port: 6379
    database: 0
  jwt:
    admin-secret-key: "${SKY_JWT_ADMIN_SECRET_KEY}"
    user-secret-key: "${SKY_JWT_USER_SECRET_KEY}"
```

将示例用户名替换成实际账号。在启动服务的终端设置数据库账号、密码与两个独立的 JWT 签名密钥，也可直接将这些值写入本地的 `config/application-dev.yml`。每个签名密钥至少 32 个字符，可用密码管理器分别生成。

```powershell
# PowerShell
$env:SKY_DATASOURCE_USERNAME = 'YOUR_MYSQL_USER'
$env:SKY_DATASOURCE_PASSWORD = '替换为本地数据库密码'
$env:SKY_JWT_ADMIN_SECRET_KEY = '替换为至少32个字符的管理端随机密钥'
$env:SKY_JWT_USER_SECRET_KEY = '替换为另一条至少32个字符的用户端随机密钥'
```

```bash
# Bash
export SKY_DATASOURCE_USERNAME='YOUR_MYSQL_USER'
export SKY_DATASOURCE_PASSWORD='替换为本地数据库密码'
export SKY_JWT_ADMIN_SECRET_KEY='替换为至少32个字符的管理端随机密钥'
export SKY_JWT_USER_SECRET_KEY='替换为另一条至少32个字符的用户端随机密钥'
```

如需从管理端新增员工，请在启动服务的环境中设置 `SKY_EMPLOYEE_INITIAL_PASSWORD`。已有员工继续使用各自的密码。

Redis 启用密码时，可在同一个本地配置文件中设置 `spring.data.redis.password`。Git 已忽略 `config/application-dev.yml`。

<details>
<summary><strong>展开外部服务配置</strong></summary>

| 功能 | 配置 | 说明 |
| --- | --- | --- |
| 微信小程序登录 | `WECHAT_APPID`、`WECHAT_SECRET`，或本地配置 `sky.wechat.appid`、`sky.wechat.secret` | 填入当前小程序的凭据，登录时使用该小程序获取的有效 `code` |
| 配送范围校验 | `SKY_SHOP_ADDRESS`、`SKY_BAIDU_AK` | 填写门店完整地址和百度地图服务端 AK，开通地理编码和轻量级驾车路线规划。下单时允许的驾车距离为 5 公里以内，含 5 公里 |
| 阿里云 OSS 上传 | `OSS_ACCESS_KEY_ID`、`OSS_ACCESS_KEY_SECRET`、`sky.alioss.region`、`sky.alioss.bucket-name` | 用于商家上传菜品图片。可通过 `sky.alioss.endpoint` 设置访问端点，通过 `sky.alioss.url` 设置返回给客户端的图片地址 |

可以把微信和 OSS 配置一起写入本地 `config/application-dev.yml` 的 `sky` 节点，以环境变量提供凭据。使用 OSS 自定义域名作为上传端点时，将 `sky.alioss.cname` 设为 `true`。

</details>

### 3. 打包并启动

在仓库根目录运行以下命令。也可以在 IDE 中导入根 `pom.xml`，运行主类 `com.sky.SkyApplication`。

```sh
mvn package
java -jar sky-server/target/sky-server-1.0-SNAPSHOT.jar
```

启动后打开 [Swagger UI](http://localhost:8080/doc.html)，可切换「管理端接口」与「客户端接口」分组。MySQL 和 Redis 就绪后，可调用免登录接口 `GET /user/shop/status` 验证 Redis 读取。首次联调时可先用管理端账号登录，再调用 `PUT /admin/shop/1` 设置营业状态。

## 下单与履约

### 订单如何流转

[![订单状态图。订单从待支付依次流转到待接单、已接单、派送中和已完成。符合取消条件的订单进入已取消。](docs/readme/order-flow.svg)](docs/readme/order-flow.svg)

| 环节 | 规则 |
| --- | --- |
| 提交订单 | 使用当前用户地址簿和购物车。配送校验通过后，在事务中写入订单及商品明细，并清空购物车 |
| 订单详情 | 从下单时保存的商品明细读取名称、规格与价格。再来一单会将原订单商品写入购物车 |
| 用户取消 | 待支付和待接单阶段可由用户取消 |
| 商家拒单与取消 | 待接单时可拒单，需填写原因。商家可取消待支付至派送中的订单，需填写取消原因 |
| 支付状态 | `payStatus` 另行记录支付进度，`0` 为未支付、`1` 为已支付、`2` 为已退款。本机模式可联调退款状态 |
| 定时处理 | 每分钟检查超过 15 分钟的待支付订单。每天凌晨 1 点检查下单已超过 60 分钟且仍在派送中的订单，并将其标为已完成 |

### 本机模拟支付

先结束上一步启动的进程，再同时启用 `dev` 和 `mock-payment`。该配置将服务绑定到本机 `127.0.0.1`，正式微信支付、退款及支付回调目前停用。

```sh
java -jar sky-server/target/sky-server-1.0-SNAPSHOT.jar "--spring.profiles.active=dev,mock-payment"
```

1. 用有效的微信小程序 `code` 登录，保存用户端令牌。模拟模式复用小程序登录。
2. 添加收货地址，用 `GET /user/addressBook/list` 取得地址 ID。向购物车加入菜品或套餐，可用 `GET /user/shoppingCart/list` 查看。
3. 调用 `POST /user/order/submit`，保存 `data.id` 和 `data.orderNumber`。管理端操作用订单 ID，支付用订单号。
4. 向 `PUT /user/order/payment` 发送 `orderNumber` 和 `payMethod: 1`。响应中 `data.mock` 为 `true` 时，前端可直接显示支付成功，商家端收到来单通知。
5. 用管理端令牌依次接单、开始派送、确认完成，订单最终状态为 `5`。可在客户端历史订单和管理端工作台核对。

> 本机模拟模式下，若门店地址沿用默认值且未配置地图 AK，可使用固定收货地址 `北京市海淀区上地十街1号辉煌国际广场`。地址簿可填写省级「北京市」、区「海淀区」和详细地址「上地十街1号辉煌国际广场」。配置地图 AK 后，系统按实际驾车距离校验。

<details>
<summary><strong>展开请求体示例</strong></summary>

**加购 · `POST /user/shoppingCart/add`**。示例中的 ID 和口味需与店铺菜单一致。购买套餐时填写 `setmealId`。

```json
{
  "dishId": 101,
  "dishFlavor": "微辣"
}
```

**下单 · `POST /user/order/submit`**。替换地址 ID、打包费和总金额。立即配送传 `deliveryStatus: 1`，预约配送传 `0` 并填写 `estimatedDeliveryTime`，时间格式为 `yyyy-MM-dd HH:mm:ss`。

```json
{
  "addressBookId": 12,
  "payMethod": 1,
  "deliveryStatus": 1,
  "tablewareNumber": 0,
  "tablewareStatus": 0,
  "packAmount": 2,
  "amount": 32.00,
  "remark": "少盐"
}
```

**模拟支付 · `PUT /user/order/payment`**。将示例订单号替换为下单响应中的 `data.orderNumber`。

```json
{
  "orderNumber": "YOUR_ORDER_NUMBER",
  "payMethod": 1
}
```

**接单 · `PUT /admin/order/confirm`**。用实际的 `data.id` 替换示例 ID。后续派送和完成请求将同一 ID 放入路径。

```json
{
  "id": 42
}
```

</details>

## 接口索引

| 接口文档 | 地址 |
| --- | --- |
| Swagger UI | [`/doc.html`](http://localhost:8080/doc.html) |
| 管理端 OpenAPI JSON | [`/v3/api-docs/admin`](http://localhost:8080/v3/api-docs/admin) |
| 用户端 OpenAPI JSON | [`/v3/api-docs/user`](http://localhost:8080/v3/api-docs/user) |

### 登录与鉴权

| 调用方 | 登录入口 | 后续请求头 |
| --- | --- | --- |
| 管理端 | `POST /admin/employee/login`，提交 `username` 和 `password` | `token: <管理端 JWT>` |
| 用户端 | `POST /user/user/login`，提交微信小程序 `code` | `authentication: <用户端 JWT>` |

从登录响应的 `data.token` 取得令牌，请求头直接填写 JWT 原值。两个登录入口及 `GET /user/shop/status` 可直接访问。

| 返回字段 | 含义 |
| --- | --- |
| `code` | `1` 表示成功，`0` 表示业务失败 |
| `msg` | 业务失败时给出原因，可用于客户端提示 |
| `data` | 业务数据。分页接口用 `data.total` 和 `data.records` 表示总条数与当前页记录 |

以下 PowerShell 示例登录管理端并查询工作台。先将示例凭据换成数据库中可用的员工账号。

```powershell
$base = 'http://localhost:8080'
$credentials = @{ username = 'YOUR_USERNAME'; password = 'YOUR_PASSWORD' } | ConvertTo-Json
$login = Invoke-RestMethod -Method Post -Uri "$base/admin/employee/login" -ContentType 'application/json' -Body $credentials
if ($login.code -ne 1) { throw $login.msg }
$headers = @{ token = $login.data.token }

Invoke-RestMethod -Method Get -Uri "$base/admin/workspace/businessData" -Headers $headers
```

### 用户端

| 模块 | 请求 | 说明 |
| --- | --- | --- |
| 分类与菜品 | `GET /user/category/list` · `GET /user/dish/list` | 获取分类后用 `categoryId` 查询在售菜品及口味 |
| 套餐 | `GET /user/setmeal/list` · `GET /user/setmeal/dish/{id}` | 按 `categoryId` 查询套餐，按套餐 ID 查内含菜品 |
| 购物车 | `POST /user/shoppingCart/add` · `POST /user/shoppingCart/sub` · `GET /user/shoppingCart/list` · `DELETE /user/shoppingCart/clean` | 按菜品、口味或套餐增减数量，支持查询与清空 |
| 地址簿 | `POST /user/addressBook` · `GET /user/addressBook/list` · `PUT /user/addressBook/default` | 新增、列表查询与设为默认地址 |
| 下单与支付 | `POST /user/order/submit` · `PUT /user/order/payment` | 下单返回订单 ID 与订单号，模拟支付按订单号更新状态 |
| 历史与详情 | `GET /user/order/historyOrders?page=1&pageSize=10` · `GET /user/order/orderDetail/{id}` | 历史订单可按 `status` 筛选，详情以当前用户的订单 ID 查询 |
| 订单操作 | `PUT /user/order/cancel/{id}` · `POST /user/order/repetition/{id}` · `GET /user/order/reminder/{id}` | 取消、恢复购物车和催单 |

### 管理端

| 业务 | 请求 | 参数与结果 |
| --- | --- | --- |
| 员工与分类 | `GET /admin/employee/page` · `GET /admin/category/page` | 分页维护员工及菜品、套餐分类 |
| 菜品与套餐 | `GET /admin/dish/page` · `GET /admin/setmeal/page` | 分页查询。状态接口通过路径传 `status`，通过查询参数传商品 `id` |
| 营业状态 | `PUT /admin/shop/{status}` · `GET /admin/shop/status` | `1` 表示营业、`0` 表示打烊 |
| 订单查询 | `GET /admin/order/conditionSearch` · `GET /admin/order/details/{id}` | 支持按条件筛选订单与查询明细 |
| 履约 | `PUT /admin/order/confirm` · `PUT /admin/order/delivery/{id}` · `PUT /admin/order/complete/{id}` | 接单用 JSON 传 `id`，派送和完成用路径参数 |
| 拒单与取消 | `PUT /admin/order/rejection` · `PUT /admin/order/cancel` | JSON 字段包括 `id` 和对应的 `rejectionReason` 或 `cancelReason` |
| 工作台 | `GET /admin/workspace/businessData` · `GET /admin/workspace/overviewOrders` · `GET /admin/workspace/overviewDishes` · `GET /admin/workspace/overviewSetmeals` | 查看营业数据与各业务概览 |
| 图片上传 | `POST /admin/common/upload` | 以 `multipart/form-data` 提交 `file`，从 `data` 读取 OSS 图片地址 |

### WebSocket 通知

管理端连接 `ws://localhost:8080/ws/{sid}`，为每个连接提供独立的 `sid`。连接收到 JSON 文本，字段包括 `type`、`orderId` 和 `content`。类型 `1` 表示来单，类型 `2` 表示催单，可用 `orderId` 查询管理端订单详情。

```json
{
  "type": 1,
  "orderId": 42,
  "content": "订单号：YOUR_ORDER_NUMBER"
}
```

## 统计口径

工作台汇总当天营业数据。菜品和套餐概览展示当前上下架数量。日期报表接收 `begin` 和 `end`，格式为 `YYYY-MM-DD`，包含首尾两天。订单报表按下单时间归属日期，用户报表按注册时间统计。

| 报表 | 请求 | 口径与字段 |
| --- | --- | --- |
| 营业额 | `GET /admin/report/turnoverStatistics` | 每天已完成订单金额合计，返回 `dateList` 和 `turnoverList` |
| 用户 | `GET /admin/report/userStatistics` | 返回每日新增 `newUserList` 和截至每日结束的累计用户数 `totalUserList` |
| 订单 | `GET /admin/report/ordersStatistics` | 有效订单为已完成订单。返回每日和区间订单数、有效订单数及 `orderCompletionRate` |
| 销量 Top 10 | `GET /admin/report/top10` | 对已完成订单按商品名称汇总销量，返回 `nameList` 和 `numberList` |
| Excel 导出 | `GET /admin/report/export` | 使用管理端令牌下载截至昨天的最近 30 天运营数据，文件名为 `运营数据统计报表.xlsx` |

营业额、用户和订单报表的日期序列与逐日数据通过逗号分隔，按相同下标对应。无新增或无订单的日期补零，累计用户数延续前一日。完成率为有效订单数除以总订单数，返回 0 到 1 的比例。工作台客单价为营业额除以有效订单数，两项比率的分母为零时返回 `0`。

## 项目结构

| Maven 模块 | 职责 |
| --- | --- |
| [sky-common](sky-common) | 统一响应、业务异常、配置对象、JWT 与外部服务工具 |
| [sky-pojo](sky-pojo) | 数据库实体、请求 DTO、响应 VO |
| [sky-server](sky-server) | Spring Boot 应用入口、控制器、业务服务、数据访问、定时任务和 WebSocket |

```text
sky-take-out/
├── pom.xml
├── sky-common/
├── sky-pojo/
└── sky-server/
    └── src/
        ├── main/
        │   ├── java/com/sky/
        │   │   ├── controller/       # 管理端与用户端接口
        │   │   ├── service/          # 业务服务
        │   │   ├── mapper/           # MyBatis 数据访问接口
        │   │   ├── task/             # 订单定时任务
        │   │   └── websocket/        # 实时通知
        │   └── resources/
        │       ├── mapper/           # MyBatis SQL 映射
        │       ├── static/           # 静态资源
        │       └── template/         # Excel 报表模板
        └── test/                     # 单元测试与 MockMvc 接口测试
```

### 技术栈与数据存储

| 组件 | 项目中的用途 |
| --- | --- |
| Java 21 · Spring Boot 4.0.9 | 提供 REST API、依赖注入、事务与定时任务 |
| MyBatis Starter 4.0.1 · Druid 1.2.28 · PageHelper 4.0.0 | SQL 映射、MySQL 连接池和服务端分页 |
| MySQL 8.0 | 存储员工、用户、菜单、地址、购物车、订单及订单明细 |
| Redis · Spring Cache | 保存营业状态，按分类缓存菜品和套餐列表。菜单变动时失效对应缓存 |
| springdoc-openapi 3.0.3 | 按 `/admin/**` 与 `/user/**` 生成两组 OpenAPI 文档 |
| JWT · WebSocket | 管理端与用户端分别签发 JWT，来单和催单通过 WebSocket 推送 |

<details>
<summary><strong>展开主要数据表</strong></summary>

| 数据域 | 数据表 |
| --- | --- |
| 人员与地址 | `employee`、`user`、`address_book` |
| 分类与菜品 | `category`、`dish`、`dish_flavor` |
| 套餐组成 | `setmeal`、`setmeal_dish` |
| 购物车与订单 | `shopping_cart`、`orders`、`order_detail` |

</details>

## 测试与排查

在仓库根目录运行 `mvn test`。[现有测试](sky-server/src/test) 使用 JUnit、Mockito 和 MockMvc 覆盖主要后端流程。

| 测试类 | 覆盖范围 |
| --- | --- |
| `OrderFlowTest` | 订单状态切换、取消、模拟支付重试及订单数据归属 |
| `DeliveryRangeValidatorTest` | 配送距离边界、本机地址与地图服务响应 |
| `CommonControllerTest` | 图片上传请求与 OSS 对象名 |
| `WorkspaceServiceTests`、`ReportFlowTests` | 工作台统计、报表日期边界、空数据和 Excel 导出 |

| 现象 | 排查方式 |
| --- | --- |
| 连接 MySQL 失败或提示表不存在 | 检查 `dev` 配置是否生效，核对连接地址、账号权限与目标库的表结构 |
| 营业状态为空或 Redis 连接失败 | 确认 Redis 实例与库编号，首次联调时通过管理端设置营业状态 |
| HTTP 401 | 重新登录，核对管理端与用户端各自的请求头和令牌 |
| 提示配送范围校验未配置 | 设置门店地址和百度地图 AK，或在本机模拟模式下使用固定测试地址 |
| 提示当前环境未开通微信支付 | 检查是否同时启用 `dev,mock-payment`，以及服务是否绑定 `127.0.0.1` |
| 客户端收不到来单消息 | 确认 WebSocket 已连接到 `/ws/{sid}`，并检查订单是否支付成功 |
| 图片上传失败 | 检查表单字段 `file`、OSS 地域、Bucket 和写入权限 |
| Swagger UI 无法打开 | 确认应用已启动，并检查端口和入口 `/doc.html` |
