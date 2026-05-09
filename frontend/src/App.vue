<template>
  <div class="app-shell">
    <aside class="sidebar">
      <div>
        <p class="sidebar-kicker">Smart Travel OS</p>
        <h1>个性化旅游系统</h1>
      </div>

      <nav class="nav-stack">
        <button
          v-for="item in navItems"
          :key="item.key"
          class="nav-btn"
          :class="{ active: currentSection === item.key }"
          @click="currentSection = item.key"
        >
          <span>{{ item.label }}</span>
          <small>{{ item.desc }}</small>
        </button>
      </nav>

      <div class="profile-card" v-if="currentUser">
        <div class="profile-head">
          <strong>{{ currentUser.displayName }}</strong>
          <span>{{ currentUser.role }}</span>
        </div>
        <p>{{ currentUser.bio || '暂无个人简介' }}</p>
        <div class="tag-row">
          <span v-for="tag in currentUser.interests" :key="tag" class="tag">{{ tag }}</span>
        </div>
      </div>
    </aside>

    <main class="content">
      <section class="hero-panel">
        <div>
          <p class="eyebrow">System Home</p>
          <h2>首页总览</h2>
          <p>本系统面向校园与景区场景，提供景点推荐、地图导航、旅游日记分享与个性化出行服务。</p>
        </div>
        <div class="hero-actions">
          <input v-model="globalSearchQuery" class="text-input" placeholder="北京邮电大学沙河校区" />
          <button class="primary-btn" @click="handleGlobalSearch">搜索</button>
        </div>
      </section>

      <section v-if="currentSection === 'home'" class="section-stack">
        <div class="panel panel-wide">
          <div class="panel-header">
            <h3>系统入口</h3>
            <p>{{ home.metrics.theme }}</p>
          </div>
          <div class="card-grid three">
            <article class="soft-card">
              <strong>推荐中心</strong>
              <span>景点、美食、日记统一推荐，基于热度、评分和兴趣融合。</span>
            </article>
            <article class="soft-card clickable-soft-card" @click="currentSection = 'diary'">
              <strong>日记中心</strong>
              <span>查看各地区旅行日记卡片流，并进入我的日记进行发布与管理。</span>
            </article>
            <article class="soft-card">
              <strong>用户中心</strong>
              <span>支持注册、登录、资料维护与个人日记管理。</span>
            </article>
          </div>
        </div>

        <div class="grid-two">
          <div class="panel">
            <div class="panel-header">
              <h3>热门景点</h3>
              <p>首页展示高热度推荐结果。</p>
            </div>
            <div class="list-block">
              <article v-for="(spot, index) in home.recommendedSpots" :key="spot.id" class="list-item">
                <strong>{{ formatTourPlaceholder(index) }}</strong>
                <span>{{ spot.category }} · {{ spot.zone }} · 评分 {{ spot.rating.toFixed(1) }}</span>
              </article>
            </div>
          </div>

          <div class="panel">
            <div class="panel-header">
              <h3>日记榜单</h3>
            </div>
            <div class="list-block">
              <article
                v-for="diary in homeCampusDiaries"
                :key="diary.id"
                class="list-item clickable"
                @click="openDiaryFromHome(diary)"
              >
                <strong>{{ diary.title }}</strong>
                <span>{{ diary.author }} · 热度 {{ diary.popularity }}</span>
              </article>
            </div>
          </div>
        </div>
      </section>

      <section v-if="currentSection === 'explore'" class="section-stack">
        <div v-if="!selectedDestination" class="section-stack">
          <div class="panel panel-wide">
            <div class="panel-header">
              <h3>推荐导航</h3>
            </div>
            <div class="destination-grid">
              <DestinationCard
                v-for="destination in destinations"
                :key="destination.id"
                :destination="destination"
                @open="openDestination"
              />
            </div>
          </div>
        </div>

        <div v-else class="section-stack">
          <div class="subpage-header">
            <button class="ghost-btn" @click="closeDestination">返回推荐导航</button>
            <div>
              <p class="eyebrow">Destination Page</p>
              <h3>{{ selectedDestination.title }}</h3>
              <p>{{ selectedDestination.description }}</p>
            </div>
            <div class="action-row compact destination-actions">
              <button class="ghost-btn" @click="openRelatedDiariesForDestination(selectedDestination)">查看相关日记</button>
            </div>
          </div>

          <div class="grid-two">
            <OpenStreetMapPanel
              v-if="mapProvider"
              :provider="mapProvider"
              :search-results="mapSearchResults"
              :route-geo-path="route.geoPath || []"
              :current-location="currentLocation"
              :selected-result-id="selectedMapPlaceId"
            />

            <div class="panel">
              <div class="panel-header panel-header-spacious">
                <h3>地图检索</h3>
              </div>
              <div class="search-bar">
                <input v-model="mapQuery" class="text-input" placeholder="输入地点，如 北京邮电大学沙河校区 / 图书馆 / 沙河高教园地铁站" />
                <button class="primary-btn" @click="searchOpenMap">搜索</button>
              </div>
              <div class="list-block tall">
                <article
                  v-for="item in mapSearchResults"
                  :key="item.placeId"
                  class="list-item clickable"
                  @click="selectedMapPlaceId = item.placeId"
                >
                  <strong>{{ item.displayName }}</strong>
                  <span>{{ item.typeLabel }}</span>
                  <span>坐标 {{ item.lat.toFixed(5) }}, {{ item.lon.toFixed(5) }}</span>
                </article>
              </div>
            </div>
          </div>

            <div class="panel planner-panel">
              <div class="panel-header">
                <h3>路径规划</h3>
                <p>支持最短距离、最短时间和混合策略。</p>
              </div>
            <div class="form-grid">
              <label>
                <span>起点</span>
                <select v-model="planner.startId">
                  <option v-for="node in plannerOptions" :key="node.id" :value="node.id">{{ node.name }}</option>
                </select>
              </label>
              <label>
                <span>终点</span>
                <select v-model="planner.endId">
                  <option v-for="node in plannerOptions" :key="node.id" :value="node.id">{{ node.name }}</option>
                </select>
              </label>
              <label>
                <span>策略</span>
                <select v-model="planner.strategy">
                  <option value="distance">最短距离</option>
                  <option value="time">最短时间</option>
                  <option value="hybrid">混合策略</option>
                </select>
              </label>
              <label>
                <span>算法</span>
                <select v-model="planner.algorithm">
                  <option value="dijkstra">Dijkstra</option>
                  <option value="astar">A*</option>
                </select>
              </label>
            </div>
            <div class="action-row compact planner-actions">
              <button class="ghost-btn" :disabled="locating" @click="useCurrentLocation">
                {{ locating ? '正在定位...' : '获取当前位置' }}
              </button>
            </div>
            <div v-if="locationStatus" class="location-status" :class="locationStatus.type">
              {{ locationStatus.text }}
            </div>
            <div v-if="currentLocation?.mappedNodeName" class="location-hint">
              当前位置已映射到：{{ currentLocation.mappedNodeName }}
              <span v-if="currentLocation.mappedDistance"> · 误差约 {{ Math.round(currentLocation.mappedDistance) }} 米</span>
            </div>
            <button class="primary-btn full planner-submit" @click="loadRoute">重新规划</button>
          </div>

          <div class="panel">
            <div class="panel-header">
              <h3>相关日记</h3>
              <p>查看与当前目的地相关的真实日记内容，并可跳转到日记广场继续浏览。</p>
            </div>
            <div v-if="relatedDestinationDiaries.length" class="diary-masonry compact">
              <DiaryCard
                v-for="diary in relatedDestinationDiaries"
                :key="diary.id"
                :diary="diary"
                :is-mine="currentUser?.displayName === diary.author"
                :show-navigate-action="false"
                @open="openDiaryDetail"
              />
            </div>
            <div v-else class="empty-state">当前目的地还没有关联日记。</div>
            <div class="action-row compact">
              <button class="ghost-btn" @click="openRelatedDiariesForDestination(selectedDestination)">前往日记广场查看全部</button>
            </div>
          </div>

          <div class="grid-three">
            <div class="panel">
              <div class="panel-header">
                <h3>景点推荐</h3>
              </div>
              <div class="list-block">
                <article v-for="spot in spots" :key="spot.id" class="list-item">
                  <strong>{{ spot.name }}</strong>
                  <span>{{ spot.category }} · 热度 {{ spot.popularity }}</span>
                </article>
              </div>
            </div>

            <div class="panel">
              <div class="panel-header">
                <h3>附近设施</h3>
              </div>
              <div class="list-block">
                <article v-for="item in nearby" :key="item.facility.id" class="list-item">
                  <strong>{{ item.facility.name }}</strong>
                  <span>{{ item.facility.category }} · {{ formatFacilityDistance(item) }}</span>
                  <span v-if="item.distanceType === 'real'">真实距离 · {{ item.facilityPoint?.label || item.facility.name }}</span>
                </article>
              </div>
            </div>

              <div class="panel">
                <div class="panel-header">
                  <h3>热门美食</h3>
                </div>
                <div class="search-bar">
                  <select v-model="foodCuisine">
                    <option value="">全部菜系</option>
                    <option value="中式快餐">中式快餐</option>
                    <option value="火锅">火锅</option>
                    <option value="西式简餐">西式简餐</option>
                  <option value="北京小吃">北京小吃</option>
                  <option value="自助餐">自助餐</option>
                  <option value="烧烤">烧烤</option>
                  <option value="粉面">粉面</option>
                  <option value="咖啡简餐">咖啡简餐</option>
                  <option value="家常菜">家常菜</option>
                </select>
                <select v-model="foodOrderBy">
                  <option value="rating">按评分排序</option>
                  <option value="popularity">按热度排序</option>
                  <option value="distance">按距离排序</option>
                </select>
                <button class="ghost-btn" @click="loadFoodRecommendations">更新排序</button>
              </div>
              <div class="list-block">
                <article v-for="food in foods" :key="food.id" class="list-item">
                  <strong>{{ food.name }}</strong>
                  <span>{{ food.restaurant }} · {{ food.cuisine }}</span>
                  <span>评分 {{ Number(food.rating).toFixed(1) }} · 热度 {{ food.popularity }}</span>
                </article>
              </div>
            </div>
          </div>
        </div>
      </section>

      <section v-if="currentSection === 'diary'" class="section-stack">
        <div class="diary-header">
          <div>
            <p class="eyebrow">Travel Notes</p>
            <h3>旅行日记广场</h3>
          </div>
          <div class="diary-tab-row">
            <button class="ghost-btn" :class="{ active: diaryView === 'feed' }" @click="diaryView = 'feed'">地区广场</button>
            <button class="ghost-btn" :class="{ active: diaryView === 'mine' }" @click="diaryView = 'mine'">我的日记</button>
          </div>
        </div>

        <div v-if="diaryView === 'feed'" class="section-stack">
          <div class="panel">
            <div class="panel-header">
              <h3>地区筛选与搜索</h3>
              <p>仅展示北京邮电大学相关旅行日记。</p>
            </div>
            <div class="search-bar">
              <select v-model="selectedDiaryRegion">
                <option v-for="region in diaryRegions" :key="region" :value="region">{{ region }}</option>
              </select>
              <input v-model="diaryQuery" class="text-input" placeholder="搜索标题、正文或作者" />
              <button class="primary-btn" @click="searchDiaryList">搜索</button>
              <button class="ghost-btn" @click="resetDiaryFeed">重置</button>
            </div>
          </div>

          <div class="diary-masonry">
            <DiaryCard
              v-for="diary in publicDiaryFeed"
              :key="diary.id"
              :diary="diary"
              :is-mine="currentUser?.displayName === diary.author"
              :show-navigate-action="canLinkDiaryToDestination(diary)"
              @open="openDiaryDetail"
              @navigate="openDiaryDestination"
            />
          </div>
          <div v-if="!publicDiaryFeed.length" class="empty-state">当前筛选条件下还没有日记内容。</div>
        </div>

        <div v-else class="grid-two">
          <div class="panel">
            <div class="panel-header">
              <h3>我的日记管理</h3>
              <p v-if="currentUser">当前登录用户：{{ currentUser.displayName }}。可以新增、编辑和删除自己的日记。</p>
              <p v-else>请先登录后再发布或管理自己的日记。</p>
            </div>
            <div v-if="currentUser" class="form-grid">
              <label>
                <span>标题</span>
                <input v-model="diaryForm.title" class="text-input" placeholder="输入日记标题" />
              </label>
              <label>
                <span>目的地</span>
                <input v-model="diaryForm.destination" class="text-input" placeholder="如 北京 / 杭州 / 成都" />
              </label>
              <label class="full-span">
                <span>兴趣标签</span>
                <input v-model="diaryForm.interestsText" class="text-input" placeholder="摄影, 建筑, 美食" />
              </label>
              <label class="full-span">
                <span>正文</span>
                <textarea v-model="diaryForm.content" rows="8" class="text-area" placeholder="记录路线、体验、美食和拍照心得"></textarea>
              </label>
            </div>
            <div v-else class="empty-state">用户未登录，当前只开放浏览功能。</div>
            <div class="action-row">
              <button class="primary-btn" :disabled="!currentUser" @click="submitDiary">{{ diaryForm.id ? '保存修改' : '发布日记' }}</button>
              <button class="ghost-btn" @click="resetDiaryForm">清空表单</button>
            </div>
          </div>

          <div class="panel">
            <div class="panel-header">
              <h3>我的日记列表</h3>
              <p>这里只显示当前登录用户发布的内容。</p>
            </div>
            <div v-if="currentUser && myDiaries.length" class="diary-masonry compact">
              <DiaryCard
                v-for="diary in myDiaries"
                :key="diary.id"
                :diary="diary"
                :is-mine="true"
                :show-actions="true"
                :show-navigate-action="canLinkDiaryToDestination(diary)"
                @open="openDiaryDetail"
                @edit="editDiary"
                @delete="removeDiary"
                @navigate="openDiaryDestination"
              />
            </div>
            <div v-else class="empty-state">当前还没有可管理的个人日记。</div>
          </div>
        </div>
      </section>

      <section v-if="currentSection === 'users'" class="section-stack">
        <div class="grid-two">
          <div class="panel">
            <div class="panel-header">
              <h3>登录 / 注册</h3>
              <p>登录后可进入“我的日记”进行发布和管理。</p>
            </div>
            <div class="form-grid">
              <label>
                <span>用户名</span>
                <input v-model="authForm.username" class="text-input" placeholder="用户名" />
              </label>
              <label>
                <span>密码</span>
                <input v-model="authForm.password" type="password" class="text-input" placeholder="密码" />
              </label>
              <label>
                <span>昵称</span>
                <input v-model="authForm.displayName" class="text-input" placeholder="注册时填写昵称" />
              </label>
              <label>
                <span>邮箱</span>
                <input v-model="authForm.email" class="text-input" placeholder="邮箱" />
              </label>
              <label class="full-span">
                <span>兴趣标签</span>
                <input v-model="authForm.interestsText" class="text-input" placeholder="摄影, 美食, 建筑" />
              </label>
            </div>
            <div class="action-row">
              <button class="primary-btn" @click="login">登录</button>
              <button class="ghost-btn" @click="register">注册</button>
              <button v-if="currentUser" class="ghost-btn danger" @click="logout">退出登录</button>
            </div>
          </div>

          <div class="panel">
            <div class="panel-header">
              <h3>个人资料</h3>
              <p>当前用户可更新昵称、邮箱、兴趣和简介。</p>
            </div>
            <div v-if="currentUser" class="form-grid">
              <label>
                <span>昵称</span>
                <input v-model="profileForm.displayName" class="text-input" />
              </label>
              <label>
                <span>邮箱</span>
                <input v-model="profileForm.email" class="text-input" />
              </label>
              <label class="full-span">
                <span>兴趣</span>
                <input v-model="profileForm.interestsText" class="text-input" />
              </label>
              <label class="full-span">
                <span>简介</span>
                <textarea v-model="profileForm.bio" rows="5" class="text-area"></textarea>
              </label>
              <button class="primary-btn full-span" @click="saveProfile">保存资料</button>
            </div>
            <div v-else class="empty-state">先登录一个用户，再编辑资料。</div>
          </div>
        </div>
      </section>

      <div v-if="message" class="toast">{{ message }}</div>
      <DiaryDetailModal
        v-if="selectedDiary"
        :diary="selectedDiary"
        :show-navigate-action="canLinkDiaryToDestination(selectedDiary)"
        @close="selectedDiary = null"
        @navigate="openDiaryDestination"
      />
    </main>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import OpenStreetMapPanel from './components/OpenStreetMapPanel.vue'
import DestinationCard from './components/DestinationCard.vue'
import DiaryCard from './components/DiaryCard.vue'
import DiaryDetailModal from './components/DiaryDetailModal.vue'
import { api } from './services/api'

const navItems = [
  { key: 'home', label: '系统首页', desc: '平台总览' },
  { key: 'explore', label: '推荐导航', desc: '地图与路线' },
  { key: 'diary', label: '日记中心', desc: '发布与管理' },
  { key: 'users', label: '用户中心', desc: '登录与资料' }
]

const currentSection = ref('home')
const message = ref('')
const interest = ref('摄影')
const globalSearchQuery = ref('北京邮电大学沙河校区')
const diaryQuery = ref('')
const diaryView = ref('feed')
const selectedDiaryRegion = ref('北京邮电大学')
const mapQuery = ref('北京邮电大学沙河校区')
const mapProvider = ref(null)
const mapSearchResults = ref([])
const selectedMapPlaceId = ref(null)
const routeSamples = ref([])
const selectedDestination = ref(null)

const home = reactive({
  metrics: {},
  recommendedSpots: [],
  recommendedFoods: [],
  recommendedDiaries: [],
  activeUsers: []
})
const mapData = reactive({ nodes: [], edges: [], namedNodes: {}, geoPoints: {} })
const route = reactive({ segments: [], totalDistance: 0, totalMinutes: 0, path: [] })
const spots = ref([])
const nearby = ref([])
const foods = ref([])
const users = ref([])
const diaryList = ref([])
const currentUser = ref(loadStoredUser())
const selectedDiary = ref(null)
const currentLocation = ref(null)
const locating = ref(false)
const locationStatus = ref(null)
const foodCuisine = ref('')
const foodOrderBy = ref('rating')

const destinations = ref([
  {
    id: 'bupt',
    title: '北京邮电大学沙河校区',
    description: '包含沙河校区与周边区域的地图展示、导航样例、路线规划与设施查询。',
    region: '北京昌平',
    mode: '校园导航',
    badge: '已开放',
    tags: ['沙河校区', '路径规划', '真实点位'],
    available: true,
    mapQuery: '北京邮电大学沙河校区'
  },
  {
    id: 'future-1',
    title: '待扩展景点',
    description: '后续可在这里补充新的校园或景区目的地导航页。',
    region: '预留',
    mode: '景区导航',
    badge: '预留',
    tags: ['可扩展', '多景点', '统一模板'],
    available: false,
    mapQuery: ''
  }
])

const activeDestinations = computed(() => destinations.value.filter((item) => item.available))

const planner = reactive({
  startId: '',
  endId: '',
  strategy: 'distance',
  algorithm: 'dijkstra'
})

const diaryForm = reactive({
  id: '',
  title: '',
  destination: '',
  content: '',
  interestsText: ''
})

const authForm = reactive({
  username: '',
  password: '',
  displayName: '',
  email: '',
  interestsText: ''
})

const profileForm = reactive({
  displayName: '',
  email: '',
  interestsText: '',
  bio: ''
})

const plannerOptions = computed(() =>
  mapData.nodes
    .filter((node) => node.type !== 'junction')
    .sort((a, b) => a.name.localeCompare(b.name, 'zh-CN'))
)
const homeCampusDiaries = computed(() => home.recommendedDiaries.filter(isBuptDiary))
const campusDiaryList = computed(() => diaryList.value.filter(isBuptDiary))
const diaryRegions = computed(() =>
  [...new Set(campusDiaryList.value.map((item) => item.destination))].sort((a, b) => a.localeCompare(b, 'zh-CN'))
)
const publicDiaryFeed = computed(() =>
  campusDiaryList.value.filter((diary) => {
    const regionMatch =
      !selectedDiaryRegion.value || selectedDiaryRegion.value === '北京邮电大学' || diary.destination === selectedDiaryRegion.value
    const query = diaryQuery.value.trim().toLowerCase()
    const queryMatch =
      !query ||
      diary.title.toLowerCase().includes(query) ||
      diary.content.toLowerCase().includes(query) ||
      diary.author.toLowerCase().includes(query) ||
      diary.destination.toLowerCase().includes(query)
    return regionMatch && queryMatch
  })
)
const relatedDestinationDiaries = computed(() => {
  if (!selectedDestination.value) return []
  return diaryList.value
    .filter((diary) => destinationMatchesDiary(selectedDestination.value, diary))
    .sort((a, b) => b.popularity - a.popularity)
    .slice(0, 4)
})
const myDiaries = computed(() => {
  if (!currentUser.value) return []
  return diaryList.value.filter((diary) => diary.author === currentUser.value.displayName)
})

function loadStoredUser() {
  try {
    const raw = window.localStorage.getItem('tour-current-user')
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

function persistUser(user) {
  if (!user) {
    window.localStorage.removeItem('tour-current-user')
    return
  }
  window.localStorage.setItem('tour-current-user', JSON.stringify(user))
}

function interestsFromText(text) {
  return text
    .split(',')
    .map((item) => item.trim())
    .filter(Boolean)
}

function formatTourPlaceholder(index) {
  return `tour-${String(index + 1).padStart(3, '0')}`
}

function formatFacilityDistance(item) {
  const distance = Number(item.distance || 0)
  const label = distance >= 1000 ? `${(distance / 1000).toFixed(2)}km` : `${distance.toFixed(1)}m`
  return item.distanceType === 'real' ? `${label}（真实距离）` : `${label}（道路距离）`
}

function formatMapTypeLabel(item) {
  const typeMap = {
    junction: '道路节点',
    building: '建筑',
    gate: '校门',
    station: '地铁站',
    canteen: '食堂',
    hospital: '医院',
    library: '图书馆',
    classroom: '教学楼',
    center: '校区中心'
  }

  return typeMap[item.type] || '地点'
}

function normalizeMapSearchResults(results) {
  return results.map((item) => ({
    ...item,
    typeLabel: formatMapTypeLabel(item)
  }))
}

function normalizeText(value) {
  return (value || '').replace(/\s+/g, '').toLowerCase()
}

function destinationMatchesDiary(destination, diary) {
  if (!destination || !diary) return false
  const destinationText = normalizeText(destination.title)
  const diaryText = normalizeText(diary.destination)
  return (
    diaryText.includes('北京邮电大学') ||
    diaryText.includes('沙河校区') ||
    destinationText.includes(diaryText) ||
    diaryText.includes(destinationText)
  )
}

function isBuptDiary(diary) {
  if (!diary) return false
  const searchable = normalizeText(
    `${diary.id || ''} ${diary.title || ''} ${diary.destination || ''} ${diary.content || ''} ${(diary.interests || []).join(' ')}`
  )
  return (
    searchable.includes('d_bupt') ||
    searchable.includes('北京邮电大学') ||
    searchable.includes('北邮') ||
    searchable.includes('沙河校区')
  )
}

function canLinkDiaryToDestination(diary) {
  return activeDestinations.value.some((destination) => destinationMatchesDiary(destination, diary))
}

function flash(text) {
  message.value = text
  window.clearTimeout(flash.timer)
  flash.timer = window.setTimeout(() => {
    message.value = ''
  }, 2500)
}

function syncCurrentUserForms() {
  if (!currentUser.value) {
    profileForm.displayName = ''
    profileForm.email = ''
    profileForm.interestsText = ''
    profileForm.bio = ''
    return
  }
  profileForm.displayName = currentUser.value.displayName
  profileForm.email = currentUser.value.email
  profileForm.interestsText = currentUser.value.interests.join(', ')
  profileForm.bio = currentUser.value.bio || ''
}

function openDestination(destination) {
  selectedDestination.value = destination
  if (destination.mapQuery) {
    mapQuery.value = destination.mapQuery
    searchOpenMap()
  }
}

function openRelatedDiariesForDestination(destination) {
  currentSection.value = 'diary'
  diaryView.value = 'feed'
  selectedDiaryRegion.value = destination.title.includes('北京邮电大学') ? '北京邮电大学' : destination.title
  diaryQuery.value = destination.title.includes('北京邮电大学') ? '北京邮电大学' : destination.title
  selectedDiary.value = null
  flash(`已切换到 ${selectedDiaryRegion.value} 相关日记`)
}

function openDiaryFromHome(diary) {
  currentSection.value = 'diary'
  diaryView.value = 'feed'
  selectedDiaryRegion.value = '北京邮电大学'
  diaryQuery.value = ''
  selectedDiary.value = diary
}

function closeDestination() {
  selectedDestination.value = null
}

async function bootstrap() {
  const [homeData, mapPayload, userList, provider, samples] = await Promise.all([
    api.homeOverview(),
    api.mapData(),
    api.users(),
    api.mapProvider(),
    api.routeSamples()
  ])
  Object.assign(home, homeData)
  mapData.nodes = mapPayload.nodes
  mapData.edges = mapPayload.edges
  mapData.namedNodes = mapPayload.namedNodes || {}
  mapData.geoPoints = mapPayload.geoPoints || {}
  users.value = userList
  mapProvider.value = provider
  routeSamples.value = samples
  if (samples.length) {
    planner.startId = samples[0].startId
    planner.endId = samples[0].endId
    planner.strategy = samples[0].strategy
    planner.algorithm = samples[0].algorithm
    Object.assign(route, samples[0].preview)
  } else if (plannerOptions.value.length >= 2) {
    planner.startId = plannerOptions.value[0].id
    planner.endId = plannerOptions.value[1].id
  }
  syncCurrentUserForms()
  await Promise.all([refreshCoreData(), loadDiaryList(), searchOpenMap()])
  if (!samples.length) {
    await loadRoute()
  }
}

async function refreshCoreData() {
  const [spotList, foodList] = await Promise.all([
    api.recommendSpots(interest.value),
    api.recommendFoods(foodCuisine.value, foodOrderBy.value, planner.startId)
  ])
  spots.value = spotList
  foods.value = foodList
}

async function loadFoodRecommendations() {
  foods.value = await api.recommendFoods(foodCuisine.value, foodOrderBy.value, planner.startId)
}

async function handleGlobalSearch() {
  const query = globalSearchQuery.value.trim()
  if (!query) {
    flash('请输入要搜索的内容')
    return
  }

  const matchedDestination = destinations.value.find((item) =>
    [item.title, item.description, item.mapQuery].some((text) => text && text.includes(query))
  )

  if (matchedDestination?.available) {
    currentSection.value = 'explore'
    openDestination(matchedDestination)
    flash(`已打开 ${matchedDestination.title}`)
    return
  }

  if (currentSection.value === 'diary') {
    diaryQuery.value = query
    await searchDiaryList()
    flash('已在日记广场中搜索')
    return
  }

  if (currentSection.value === 'explore' && selectedDestination.value) {
    mapQuery.value = query
    await searchOpenMap()
    flash('已在地图中搜索地点')
    return
  }

  interest.value = query
  await refreshCoreData()
  flash('已更新推荐结果')
}

async function loadRoute() {
  if (!planner.startId || !planner.endId) {
    return
  }
  const routeData = await api.planRoute({
    startId: planner.startId,
    endId: planner.endId,
    strategy: planner.strategy,
    algorithm: planner.algorithm
  })
  Object.assign(route, routeData)
  nearby.value = await api.nearbyFacilities(planner.startId, currentLocation.value)
  await loadFoodRecommendations()
}

function applyRouteSample(sample) {
  planner.startId = sample.startId
  planner.endId = sample.endId
  planner.strategy = sample.strategy
  planner.algorithm = sample.algorithm
  Object.assign(route, sample.preview)
  flash(`已加载样例路线：${sample.title}`)
}

async function searchOpenMap() {
  if (!mapQuery.value.trim()) {
    mapSearchResults.value = []
    selectedMapPlaceId.value = null
    return
  }
  mapSearchResults.value = normalizeMapSearchResults(await api.mapSearch(mapQuery.value))
  selectedMapPlaceId.value = mapSearchResults.value[0]?.placeId ?? null
}

function setLocationStatus(type, text) {
  locationStatus.value = { type, text }
}

function geolocationErrorMessage(error) {
  if (error?.code === 1) {
    return '定位权限被拒绝，请在浏览器地址栏左侧的位置权限中改为允许。'
  }
  if (error?.code === 2) {
    return '浏览器已获得权限，但系统暂时无法提供坐标。请检查 Windows 定位服务、Wi-Fi 或网络定位。'
  }
  if (error?.code === 3) {
    return '定位请求超时，请确认系统定位服务可用后重试。'
  }
  return '定位失败，请检查浏览器和系统定位权限。'
}

async function readGeolocationPermission() {
  if (!navigator.permissions?.query) {
    return 'unknown'
  }
  try {
    const result = await navigator.permissions.query({ name: 'geolocation' })
    return result.state
  } catch {
    return 'unknown'
  }
}

function getCurrentPosition() {
  return new Promise((resolve, reject) => {
    navigator.geolocation.getCurrentPosition(resolve, reject, {
      enableHighAccuracy: true,
      timeout: 15000,
      maximumAge: 30000
    })
  })
}

async function useCurrentLocation() {
  locationStatus.value = null
  if (!navigator.geolocation) {
    const text = '当前浏览器不支持定位功能'
    setLocationStatus('error', text)
    flash(text)
    return
  }
  if (!window.isSecureContext) {
    const text = '当前页面不是安全上下文。请使用 localhost、127.0.0.1 或 HTTPS 访问后再定位。'
    setLocationStatus('error', text)
    flash(text)
    return
  }
  locating.value = true
  const permissionState = await readGeolocationPermission()
  if (permissionState === 'denied') {
    const text = '浏览器定位权限当前为“已阻止”，请在地址栏左侧重新允许位置权限。'
    setLocationStatus('error', text)
    flash(text)
    locating.value = false
    return
  }

  setLocationStatus('info', permissionState === 'granted' ? '浏览器已允许定位，正在读取坐标...' : '等待浏览器授权并读取坐标...')
  let position
  try {
    position = await getCurrentPosition()
  } catch (error) {
    const text = geolocationErrorMessage(error)
    setLocationStatus('error', text)
    flash(text)
    console.error(error)
    locating.value = false
    return
  }

  try {
    const { latitude, longitude, accuracy } = position.coords
    setLocationStatus('info', `已获得坐标 ${latitude.toFixed(6)}, ${longitude.toFixed(6)}，正在映射到校园路网...`)
    const context = await api.currentLocationContext(latitude, longitude)
    currentLocation.value = {
      lat: latitude,
      lon: longitude,
      accuracy,
      mappedNodeId: context.mappedNodeId,
      mappedNodeName: context.mappedNodeName,
      mappedDistance: context.mappedDistance,
      mappedPoint: context.mappedPoint
    }
    planner.startId = context.mappedNodeId
    nearby.value = context.nearby || []
    await loadFoodRecommendations()
    if (planner.endId) {
      await loadRoute()
    }
    setLocationStatus('success', `定位成功：精度约 ${Math.round(accuracy)} 米，已映射到 ${context.mappedNodeName}`)
    flash(`已定位到 ${context.mappedNodeName}`)
  } catch (error) {
    const text = '已获得浏览器定位，但后端校园路网映射失败。请确认后端 8080 服务已启动，前端通过 /api 代理访问。'
    setLocationStatus('error', text)
    flash(text)
    console.error(error)
  } finally {
    locating.value = false
  }
}

async function loadDiaryList() {
  const result = await api.listDiaries()
  diaryList.value = result.items.filter(isBuptDiary)
}

async function searchDiaryList() {
  if (!diaryQuery.value.trim()) {
    await loadDiaryList()
    return
  }
  const result = await api.searchDiaries(diaryQuery.value)
  diaryList.value = result.items.filter(isBuptDiary)
}

function resetDiaryFeed() {
  diaryQuery.value = ''
  selectedDiaryRegion.value = '北京邮电大学'
  loadDiaryList()
}

async function openDiaryDetail(diary) {
  selectedDiary.value = await api.getDiary(diary.id)
}

function openDiaryDestination(diary) {
  const matchedDestination = activeDestinations.value.find((destination) => destinationMatchesDiary(destination, diary))
  if (!matchedDestination) {
    flash('当前日记暂未关联推荐导航页面')
    return
  }
  selectedDiary.value = null
  currentSection.value = 'explore'
  openDestination(matchedDestination)
  flash(`已打开 ${matchedDestination.title} 推荐导航页`)
}

async function submitDiary() {
  if (!currentUser.value) {
    flash('请先登录后再发布日记')
    currentSection.value = 'users'
    return
  }
  const payload = {
    title: diaryForm.title,
    destination: diaryForm.destination,
    author: currentUser.value.displayName,
    content: diaryForm.content,
    media: [],
    interests: interestsFromText(diaryForm.interestsText)
  }
  if (diaryForm.id) {
    await api.updateDiary(diaryForm.id, payload)
    flash('日记已更新')
  } else {
    await api.createDiary(payload)
    flash('日记已发布')
  }
  resetDiaryForm()
  await loadDiaryList()
  diaryView.value = 'mine'
}

function editDiary(diary) {
  if (!currentUser.value || diary.author !== currentUser.value.displayName) {
    flash('只能编辑自己的日记')
    return
  }
  diaryForm.id = diary.id
  diaryForm.title = diary.title
  diaryForm.destination = diary.destination
  diaryForm.content = diary.content
  diaryForm.interestsText = (diary.interests || []).join(', ')
}

function resetDiaryForm() {
  diaryForm.id = ''
  diaryForm.title = ''
  diaryForm.destination = ''
  diaryForm.content = ''
  diaryForm.interestsText = ''
}

async function removeDiary(diaryOrId) {
  const diary = typeof diaryOrId === 'string' ? diaryList.value.find((item) => item.id === diaryOrId) : diaryOrId
  if (!diary) return
  if (!currentUser.value || diary.author !== currentUser.value.displayName) {
    flash('只能删除自己的日记')
    return
  }
  await api.deleteDiary(diary.id)
  flash('日记已删除')
  await loadDiaryList()
}

async function login() {
  currentUser.value = await api.login({
    username: authForm.username,
    password: authForm.password
  })
  persistUser(currentUser.value)
  syncCurrentUserForms()
  resetDiaryForm()
  flash(`欢迎回来，${currentUser.value.displayName}`)
}

async function register() {
  currentUser.value = await api.register({
    username: authForm.username,
    password: authForm.password,
    displayName: authForm.displayName,
    email: authForm.email,
    interests: interestsFromText(authForm.interestsText),
    bio: '新注册用户'
  })
  persistUser(currentUser.value)
  users.value = await api.users()
  syncCurrentUserForms()
  resetDiaryForm()
  flash(`注册成功，当前用户：${currentUser.value.displayName}`)
}

async function saveProfile() {
  if (!currentUser.value) return
  currentUser.value = await api.updateUser(currentUser.value.id, {
    displayName: profileForm.displayName,
    email: profileForm.email,
    interests: interestsFromText(profileForm.interestsText),
    bio: profileForm.bio
  })
  persistUser(currentUser.value)
  syncCurrentUserForms()
  users.value = await api.users()
  flash('个人资料已保存')
}

function logout() {
  currentUser.value = null
  persistUser(null)
  syncCurrentUserForms()
  resetDiaryForm()
  flash('已退出登录')
}

onMounted(() => {
  bootstrap().catch((error) => {
    console.error(error)
    flash('初始化失败，请检查后端是否已启动')
  })
})
</script>
