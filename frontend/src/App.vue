<template>
  <div class="app-shell">
    <div class="scene-glow scene-glow-a"></div>
    <div class="scene-glow scene-glow-b"></div>
    <div class="scene-split"></div>

    <aside class="sidebar">
      <div class="brand-card">
        <div class="brand-mark">T</div>
        <p class="sidebar-kicker">Smart Travel OS</p>
        <h1>个性化旅游系统</h1>
        <p class="sidebar-copy">真实地点检索、路线导航、旅游日记与用户资料统一管理。</p>
      </div>

      <nav class="nav-stack">
        <button
          v-for="item in navItems"
          :key="item.key"
          class="nav-btn"
          :class="{ active: currentSection === item.key }"
          @click="switchSection(item.key)"
        >
          <span>{{ item.label }}</span>
          <small>{{ item.desc }}</small>
        </button>
      </nav>

      <div class="profile-card" v-if="currentUser">
        <div class="profile-head">
          <strong>{{ currentUser.displayName }}</strong>
          <span>{{ currentUserRoleLabel }}</span>
        </div>
        <p>{{ currentUser.bio || '暂无个人简介' }}</p>
        <div class="tag-row">
          <span v-for="tag in currentUser.interests" :key="tag" class="tag">{{ tag }}</span>
        </div>
      </div>
    </aside>

    <main class="content">
      <header class="topbar">
        <div>
          <p class="topbar-kicker">Travel Intelligence Console</p>
          <h2>{{ currentSectionTitle }}</h2>
        </div>
        <div class="topbar-actions">
          <button class="icon-pill" title="消息提醒">⌁</button>
          <button class="icon-pill" title="系统设置">⚙</button>
          <button v-if="!currentUser" class="login-chip" @click="goAuth('login')">
            <span class="avatar-ring guest-avatar">游</span>
            <span>登录 / 注册</span>
          </button>
          <button v-else class="user-chip" @click="goAuth('profile')">
            <span class="avatar-ring">{{ currentUser.displayName.slice(0, 1).toUpperCase() }}</span>
            <span>
              <strong>{{ currentUser.displayName }}</strong>
              <small>{{ currentUserRoleLabel }}</small>
            </span>
          </button>
        </div>
      </header>

      <section v-if="currentSection === 'travel'" class="section-stack">
        <div class="search-panel travel-hero">
          <div class="brand-block">
            <p>Travel Recommendation</p>
            <h2>当地景点与高校推荐榜</h2>
            <span>先选择当前城市和兴趣，系统按热度、评价和兴趣匹配推荐当地景点与学校；点击榜单卡片后进入独立介绍和导航地图。</span>
          </div>

          <div class="search-grid">
            <label>
              <span>当前地点 / 城市</span>
              <input v-model="city" class="text-input" placeholder="北京 / 上海 / 成都" />
            </label>
            <label>
              <span>名称、类别、关键字</span>
              <input v-model="keyword" class="text-input" placeholder="故宫、博物馆、海边、古镇..." @keyup.enter="loadScenicPlaces" />
            </label>
            <label>
              <span>个人兴趣</span>
              <input v-model="travelInterest" class="text-input" placeholder="摄影 / 历史 / 校园 / 亲子" @keyup.enter="loadScenicPlaces" />
            </label>
            <label>
              <span>推荐类别</span>
              <select v-model="travelCategory">
                <option value="">全部景点和学校</option>
                <option value="scenic">旅游景点</option>
                <option value="school">高校 / 学校</option>
                <option value="museum">博物馆展馆</option>
                <option value="nature">自然公园</option>
              </select>
            </label>
            <label>
              <span>排序策略</span>
              <select v-model="travelOrderBy">
                <option value="popularity">旅游热度优先</option>
                <option value="rating">评价优先</option>
                <option value="interest">个人兴趣优先</option>
              </select>
            </label>
            <button class="primary-btn" :disabled="loading" @click="loadScenicPlaces">
              {{ loading ? '推荐中' : '生成推荐榜' }}
            </button>
          </div>

          <div v-if="configWarning" class="notice warning">{{ configWarning }}</div>
        </div>

        <section v-if="travelView === 'list'" class="recommend-shell">
          <div class="recommend-toolbar">
            <div>
              <p class="eyebrow">Top 10 without full sort</p>
              <h3>{{ travelQuery.city }} 推荐榜</h3>
              <span>按{{ travelOrderLabel }}从 {{ scenicPlaces.length }} 个动态地点中选出前 {{ rankedTravelPlaces.length }} 个，包含景点和高校。</span>
            </div>
            <div class="recommend-pills">
              <span>热度</span>
              <span>评价</span>
              <span>兴趣匹配</span>
            </div>
          </div>

          <div class="recommend-list">
            <article
              v-for="(place, index) in rankedTravelPlaces"
              :key="place.id"
              class="recommend-card"
              @click="openTravelDetail(place)"
            >
              <div class="rank-badge">No.{{ index + 1 }}</div>
              <img :src="placeImage(place)" :alt="place.name" />
              <div class="recommend-body">
                <div class="recommend-title">
                  <div>
                    <strong>{{ place.name }}</strong>
                    <span>{{ compactAddress(place) }}</span>
                  </div>
                  <small>{{ placeCategory(place) }}</small>
                </div>
                <p>{{ placeSummary(place) }}</p>
                <div class="score-grid">
                    <span>旅游热度 <b>{{ placePopularity(place) }}</b></span>
                  <span>评价 <b>{{ formatScore(placeRating(place)) }}</b></span>
                  <span>兴趣 <b>{{ placeInterestScore(place) }}</b></span>
                </div>
              </div>
              <button class="ghost-btn small" @click.stop="openTravelDetail(place)">查看介绍</button>
            </article>
          </div>

          <div v-if="!rankedTravelPlaces.length" class="empty-state">还没有推荐结果，请换一个城市、类别或关键字重新生成。</div>
        </section>

        <section v-else class="travel-detail-page">
          <button class="ghost-btn" @click="backToTravelList">返回推荐榜</button>

          <article v-if="selectedRecommendation" class="destination-profile">
            <img :src="placeImage(selectedRecommendation)" :alt="selectedRecommendation.name" />
            <div>
              <p class="eyebrow">{{ placeCategory(selectedRecommendation) }}</p>
              <h2>{{ selectedRecommendation.name }}</h2>
              <p>{{ placeSummary(selectedRecommendation) }}</p>
              <div class="score-grid wide">
                <span>旅游热度 <b>{{ placePopularity(selectedRecommendation) }}</b></span>
                <span>综合评价 <b>{{ formatScore(placeRating(selectedRecommendation)) }}</b></span>
                <span>兴趣匹配 <b>{{ placeInterestScore(selectedRecommendation) }}</b></span>
                <span>开放时间 <b>{{ selectedRecommendation.openTime || '以景区/学校公告为准' }}</b></span>
              </div>
              <div class="action-row">
                <button class="primary-btn" @click="setRoutePoint('destination', selectedRecommendation)">设为旅游目的地</button>
                <button class="ghost-btn" @click="setRoutePoint('origin', selectedRecommendation)">设为当前位置</button>
                <button class="ghost-btn" :disabled="internalLoading" @click="enterInternalNavigation(selectedRecommendation)">进入内部导航</button>
              </div>
            </div>
          </article>

          <section class="workspace travel-map-workspace">
            <AmapPanel
              class="map-area"
              :config="amapConfig"
              :places="mapPlaces"
              :selected-place-id="selectedPlace?.id || ''"
              :route-path="route?.path || []"
              @select="selectPlace"
            />

            <aside class="side-panel">
              <div class="panel-header">
                <div>
                  <p>Navigation</p>
                  <h3>导航地图</h3>
                </div>
              </div>

              <div class="route-picked">
                <div>
                  <small>当前位置</small>
                  <strong>{{ originPlace?.name || '未选择' }}</strong>
                </div>
                <div>
                  <small>目的地</small>
                  <strong>{{ destinationPlace?.name || selectedRecommendation?.name || '未选择' }}</strong>
                </div>
                <button class="primary-btn full" :disabled="!canRoute || routing" @click="planRoute">
                  {{ routing ? '规划中' : '开始导航' }}
                </button>
              </div>

              <div v-if="route" class="route-summary">
                <strong>{{ formatDistance(route.distance) }}</strong>
                <span>预计 {{ formatDuration(route.duration) }}</span>
              </div>
              <ol v-if="route?.instructions?.length" class="instruction-list compact">
                <li v-for="step in route.instructions" :key="step">{{ step }}</li>
              </ol>
              <div v-else class="empty-state">把一个地点设为当前位置、另一个地点设为目的地后，即可调用高德路线规划。</div>
            </aside>
          </section>

          <section class="detail-grid">
            <article class="panel">
              <div class="panel-header">
                <div>
                  <p>Nearby</p>
                  <h3>附近美食与评分</h3>
                </div>
                <button class="ghost-btn" :disabled="!selectedPlace || foodLoading" @click="loadFoods">
                  {{ foodLoading ? '加载中' : '刷新美食' }}
                </button>
              </div>
              <div v-if="selectedPlace" class="selected-place">当前地点：{{ selectedPlace.name }}</div>
              <div class="food-filter-grid">
                <label>
                  <span>美食模糊查询</span>
                  <input v-model="foodQuery" class="text-input" placeholder="美食名称 / 菜系 / 饭店或窗口" @keyup.enter="applyFoodRecommendation" />
                </label>
                <label>
                  <span>菜系过滤</span>
                  <select v-model="foodCuisine" @change="applyFoodRecommendation">
                    <option value="">全部菜系</option>
                    <option v-for="cuisine in foodCuisineOptions" :key="cuisine" :value="cuisine">{{ cuisine }}</option>
                  </select>
                </label>
                <label>
                  <span>排序策略</span>
                  <select v-model="foodOrderBy" @change="applyFoodRecommendation">
                    <option value="rating">评价优先</option>
                    <option value="popularity">热度优先</option>
                    <option value="distance">距离优先</option>
                  </select>
                </label>
                <button class="ghost-btn" @click="applyFoodRecommendation">筛选排序</button>
              </div>
              <p class="food-ranking-note">
                {{ foodOrderLabel }}，从 {{ filteredFoodCount }} 个匹配美食中取前 {{ rankedFoods.length }} 个。
              </p>
              <div class="food-list">
                <article v-for="(food, index) in rankedFoods" :key="food.id" class="food-card">
                  <div>
                    <strong>No.{{ index + 1 }} {{ food.name }}</strong>
                    <span>{{ food.address || food.businessArea || food.district }}</span>
                    <small>
                      {{ foodCuisineOf(food) }} · 热度 {{ foodPopularity(food) }} · 评价 {{ formatScore(foodRating(food)) }} · 距离 {{ foodDistanceText(food) }}
                      <template v-if="food.cost"> · 人均 {{ Math.round(food.cost) }} 元</template>
                      <template v-if="food.userRating"> · 用户评分 {{ food.userRating.toFixed(1) }} / {{ food.userRatingCount }} 人</template>
                    </small>
                    <small v-if="foodQuery.trim()">匹配内容：{{ foodMatchHint(food) }}</small>
                    <div class="mini-actions">
                      <button class="ghost-btn small" @click="setRoutePoint('origin', food)">设为当前位置</button>
                      <button class="ghost-btn small" @click="setRoutePoint('destination', food)">设为目的地</button>
                    </div>
                  </div>
                  <div class="rating-row" aria-label="美食评分">
                    <button
                      v-for="score in 5"
                      :key="`${food.id}-${score}`"
                      class="star-btn"
                      :class="{ active: score <= Math.round(food.userRating || food.rating || 0) }"
                      @click="rateFood(food, score)"
                    >
                      ★
                    </button>
                  </div>
                </article>
              </div>
              <div v-if="!rankedFoods.length" class="empty-state">暂无匹配美食，可换一个菜系、名称或饭店窗口关键字。</div>
            </article>

            <article class="panel">
              <div class="panel-header">
                <div>
                  <p>More</p>
                  <h3>同城候选地点</h3>
                </div>
                <span>{{ scenicPlaces.length }} 个</span>
              </div>
              <div class="place-list compact">
                <article
                  v-for="place in rankedTravelPlaces"
                  :key="`candidate-${place.id}`"
                  class="place-card"
                  :class="{ active: selectedPlace?.id === place.id }"
                  @click="openTravelDetail(place)"
                >
                  <img :src="placeImage(place)" :alt="place.name" />
                  <div>
                    <strong>{{ place.name }}</strong>
                    <span>{{ compactAddress(place) }}</span>
                    <small>{{ placeCategory(place) }} · 热度 {{ placePopularity(place) }}</small>
                  </div>
                </article>
              </div>
            </article>
          </section>
        </section>
      </section>

      <section v-if="currentSection === 'internal'" class="section-stack">
        <div class="search-panel">
          <div class="brand-block">
            <p>Internal Graph Navigation</p>
            <h2>{{ internalResolveForm.name || '北京邮电大学沙河校区内部导航' }}</h2>
            <span>内部导航当前复用北京邮电大学沙河校区模板，进入不同景点时仅同步显示名称。</span>
          </div>
          <div class="search-grid">
            <label>
              <span>内部地图名称</span>
              <input v-model="internalResolveForm.name" class="text-input" readonly />
            </label>
            <label>
              <span>纬度</span>
              <input v-model.number="internalResolveForm.lat" class="text-input" type="number" step="0.000001" readonly />
            </label>
            <label>
              <span>经度</span>
              <input v-model.number="internalResolveForm.lon" class="text-input" type="number" step="0.000001" readonly />
            </label>
            <button class="primary-btn" :disabled="internalLoading" @click="resolveInternalSite">
              {{ internalLoading ? '加载中' : '加载校区内部地图' }}
            </button>
          </div>
          <div v-if="internalSite" class="notice" :class="{ warning: internalSite.status !== 'ready' }">
            数据状态：{{ internalSite.status }} · 节点 {{ internalQuality.nodeCount || 0 }} · 边 {{ internalQuality.edgeCount || 0 }}
            · 设施 {{ internalQuality.facilityCount || 0 }} · 来源 {{ internalQuality.source || 'Built-in BUPT Shahe campus graph' }}
            <span v-if="internalQuality.sourceDetail"> · {{ internalQuality.sourceDetail }}</span>
          </div>
          <div class="search-grid indoor-entry-grid">
            <label>
              <span>教学楼室内导航</span>
              <select v-model="selectedIndoorBuildingId">
                <option v-for="building in indoorBuildings" :key="building.buildingId" :value="building.buildingId">
                  {{ building.name }} · {{ building.floorCount }} 层
                </option>
              </select>
            </label>
            <button class="ghost-btn" :disabled="!selectedIndoorBuildingId || indoorLoading" @click="enterIndoorNavigation">
              {{ indoorMode ? '刷新室内地图' : '进入室内导航' }}
            </button>
            <button v-if="indoorMode" class="ghost-btn" @click="exitIndoorNavigation">返回校区地图</button>
          </div>
        </div>

        <section class="workspace">
          <IndoorMapPanel
            v-if="indoorMode"
            class="map-area"
            :building="indoorMap.building"
            :floors="indoorMap.floors || []"
            :nodes="indoorMap.nodes || []"
            :route="indoorRoute"
          />
          <InternalAmapPanel
            v-else
            class="map-area"
            :config="amapConfig"
            :nodes="internalMap.nodes || []"
            :facilities="internalMap.facilities || []"
            :geo-points="internalMap.geoPoints || {}"
            :selected-node-id="internalRouteForm.targetNodeId || internalRouteForm.startNodeId"
            :route-node-ids="internalRouteNodeIds"
            :route-geo-path="internalRoute?.geoPath || []"
            @select="selectInternalNode"
          />

          <aside class="side-panel">
            <div class="panel-header">
              <div>
                <p>{{ indoorMode ? 'Indoor' : 'Route' }}</p>
                <h3>{{ indoorMode ? '室内路线规划' : '内部路线规划' }}</h3>
              </div>
              <span>{{ indoorMode ? `${indoorNamedNodes.length} 个室内点` : `${internalNamedNodes.length} 个可选点` }}</span>
            </div>

            <div v-if="!indoorMode" class="form-grid single-column">
              <label>
                <span>起点</span>
                <select v-model="internalRouteForm.startNodeId">
                  <option v-for="node in internalNamedNodes" :key="`start-${node.id}`" :value="node.id">{{ node.name }}</option>
                </select>
              </label>
              <label>
                <span>目标点</span>
                <select v-model="internalRouteForm.targetNodeId">
                  <option v-for="node in internalNamedNodes" :key="`target-${node.id}`" :value="node.id">{{ node.name }}</option>
                </select>
              </label>
              <label>
                <span>途经点</span>
                <select v-model="internalRouteForm.viaNodeId">
                  <option value="">不设置途经点</option>
                  <option v-for="node in internalViaCandidates" :key="`via-${node.id}`" :value="node.id">{{ node.name }}</option>
                </select>
              </label>
              <button class="ghost-btn full" :disabled="!internalRouteForm.viaNodeId" @click="addInternalViaNode">
                添加途经点
              </button>
              <div v-if="internalViaNodes.length" class="selected-tags full">
                <button v-for="node in internalViaNodes" :key="node.id" type="button" @click="removeInternalViaNode(node.id)">
                  {{ node.name }} ×
                </button>
              </div>
              <label>
                <span>策略</span>
                <select v-model="internalRouteForm.strategy">
                  <option value="distance">最短距离</option>
                  <option value="time">最短时间</option>
                </select>
              </label>
              <label>
                <span>交通方式</span>
                <select v-model="internalRouteForm.mode">
                  <option value="walking">步行</option>
                  <option value="bike">自行车（仅自行车道路）</option>
                  <option value="hybrid">混合（步行+自行车择优）</option>
                </select>
              </label>
              <label>
                <span>算法</span>
                <select v-model="internalRouteForm.algorithm">
                  <option value="astar">A*</option>
                  <option value="dijkstra">Dijkstra</option>
                </select>
              </label>
              <label class="checkbox-row">
                <input v-model="internalRouteForm.returnToStart" type="checkbox" />
                <span>游览后返回起点</span>
              </label>
              <button class="primary-btn full" :disabled="!canPlanInternalRoute || internalRouting" @click="planInternalRoute">
                {{ internalRouting ? '规划中' : '规划内部路线' }}
              </button>
            </div>

            <div v-else class="form-grid single-column">
              <label>
                <span>室内起点</span>
                <select v-model="indoorRouteForm.startNodeId">
                  <option v-for="node in indoorNamedNodes" :key="`in-start-${node.id}`" :value="node.id">
                    {{ node.floor }}F · {{ node.name }}
                  </option>
                </select>
              </label>
              <label>
                <span>室内终点</span>
                <select v-model="indoorRouteForm.targetNodeId">
                  <option v-for="node in indoorNamedNodes" :key="`in-target-${node.id}`" :value="node.id">
                    {{ node.floor }}F · {{ node.name }}
                  </option>
                </select>
              </label>
              <label>
                <span>策略</span>
                <select v-model="indoorRouteForm.strategy">
                  <option value="time">最短时间</option>
                  <option value="distance">最短距离</option>
                </select>
              </label>
              <button class="primary-btn full" :disabled="!canPlanIndoorRoute || indoorRouting" @click="planIndoorRoute">
                {{ indoorRouting ? '规划中' : '规划室内路线' }}
              </button>
              <div class="notice">
                支持大门到电梯、楼层间电梯导航，以及同楼层走廊到房间导航。
              </div>
            </div>

            <div v-if="!indoorMode" class="panel-header compact-top">
              <div>
                <p>Nearby</p>
                <h3>附近设施</h3>
              </div>
            </div>
            <div v-if="!indoorMode" class="form-grid single-column">
              <label>
                <span>设施类别</span>
                <select v-model="internalFacilityCategory">
                  <option value="">全部</option>
                  <option v-for="category in internalFacilityCategories" :key="category" :value="category">{{ category }}</option>
                </select>
              </label>
              <button class="ghost-btn full" :disabled="!internalRouteForm.startNodeId || internalNearbyLoading" @click="loadInternalNearby">
                {{ internalNearbyLoading ? '查询中' : '按路网距离查询' }}
              </button>
            </div>
          </aside>
        </section>

        <section class="detail-grid">
          <article class="panel">
            <div class="panel-header">
              <h3>内部路径详情</h3>
            </div>
            <div v-if="internalRoute" class="route-summary">
              <strong>{{ formatDistance(internalRoute.totalDistance) }}</strong>
              <span>预计 {{ Number(internalRoute.totalMinutes || 0).toFixed(1) }} 分钟</span>
            </div>
            <div v-if="indoorRoute" class="route-summary">
              <strong>{{ formatDistance(indoorRoute.totalDistance) }}</strong>
              <span>预计 {{ Number(indoorRoute.totalMinutes || 0).toFixed(1) }} 分钟</span>
            </div>
            <ol v-if="internalRoute?.instructions?.length" class="instruction-list">
              <li v-for="step in internalRoute.instructions" :key="step">{{ step }}</li>
            </ol>
            <ol v-else-if="indoorRoute?.instructions?.length" class="instruction-list">
              <li v-for="step in indoorRoute.instructions" :key="step">{{ step }}</li>
            </ol>
            <div v-else class="empty-state">构建地图后选择起点和目标点进行规划。</div>
          </article>
          <article class="panel">
            <div class="panel-header">
              <h3>路网附近设施</h3>
            </div>
            <div class="food-list">
              <article v-for="item in internalNearby" :key="item.facility.id" class="food-card">
                <div>
                  <strong>{{ item.facility.name }}</strong>
                  <span>{{ item.facility.category }}</span>
                  <small>路网距离 {{ formatDistance(item.distance) }}</small>
                </div>
              </article>
            </div>
            <div v-if="!internalNearby.length" class="empty-state">附近设施结果会按内部道路距离排序。</div>
          </article>
        </section>
      </section>

      <section v-if="currentSection === 'diary'" class="section-stack">
        <div class="diary-header">
          <div>
            <p class="eyebrow">Travel Notes</p>
            <h3>旅行日记广场</h3>
          </div>
          <div class="diary-tab-row">
            <button class="ghost-btn" :class="{ active: diaryView === 'feed' }" @click="diaryView = 'feed'">地区广场</button>
            <button class="ghost-btn" :class="{ active: diaryView === 'create' }" @click="openDiaryComposer()">发布日记</button>
            <button class="ghost-btn" :class="{ active: diaryView === 'mine' }" @click="diaryView = 'mine'">我的日记</button>
          </div>
        </div>

        <div v-if="diaryView === 'feed'" class="section-stack">
          <div class="panel">
            <div class="panel-header">
              <div>
                <p>Diary Search & Ranking</p>
                <h3>日记推荐、查找与全文检索</h3>
              </div>
              <span>{{ diarySearchModeLabel }} · {{ publicDiaryFeed.length }} 篇</span>
            </div>
            <div class="diary-search-grid">
              <label>
                <span>广场地区</span>
                <select v-model="selectedDiaryRegion">
                  <option value="">全部地区</option>
                  <option v-for="region in diaryRegions" :key="region" :value="region">{{ region }}</option>
                </select>
              </label>
              <label>
                <span>个人兴趣推荐</span>
                <input v-model="diaryInterest" class="text-input" placeholder="摄影 / 美食 / 校园 / 夜景" @keyup.enter="loadDiaryRecommendations" />
              </label>
              <label>
                <span>推荐排序</span>
                <select v-model="diaryOrderBy" @change="refreshDiaryByMode">
                  <option value="popularity">热度优先</option>
                  <option value="rating">评价优先</option>
                  <option value="interest">个人兴趣优先</option>
                </select>
              </label>
              <button class="primary-btn" @click="loadDiaryRecommendations">推荐日记 Top10</button>

              <label>
                <span>目的地相关日记</span>
                <input v-model="diaryDestinationQuery" class="text-input" placeholder="如 北京邮电大学 / 故宫 / 外滩" @keyup.enter="searchDiariesByDestination" />
              </label>
              <button class="ghost-btn" @click="searchDiariesByDestination">按目的地查找</button>

              <label>
                <span>日记名称精确查询</span>
                <input v-model="diaryExactTitle" class="text-input" placeholder="输入完整日记标题" @keyup.enter="searchDiaryExactTitle" />
              </label>
              <button class="ghost-btn" @click="searchDiaryExactTitle">精确查询</button>

              <label class="full-span">
                <span>全文检索</span>
                <input v-model="diaryQuery" class="text-input" placeholder="搜索正文、标题、作者、目的地内容" @keyup.enter="searchDiaryList" />
              </label>
              <div class="action-row full-span">
                <button class="ghost-btn" @click="searchDiaryList">全文检索</button>
                <button class="ghost-btn" @click="resetDiaryFeed">重置广场</button>
              </div>
            </div>
          </div>

          <div class="diary-masonry">
            <DiaryCard
              v-for="diary in publicDiaryFeed"
              :key="diary.id"
              :diary="diary"
              :is-mine="currentUser?.displayName === diary.author"
              :show-navigate-action="true"
              @open="openDiaryDetail"
              @navigate="openDiaryDestination"
            />
          </div>
          <div v-if="!publicDiaryFeed.length" class="empty-state">当前筛选条件下还没有日记内容。</div>
        </div>

        <div v-else-if="diaryView === 'create'" class="diary-compose-layout">
          <div class="panel compose-panel">
            <div class="panel-header">
              <div>
                <p>Write</p>
                <h3>{{ diaryForm.id ? '编辑日记' : '发布新日记' }}</h3>
              </div>
              <p v-if="currentUser">当前登录用户：{{ currentUser.displayName }}</p>
              <p v-else>请先登录后再发布或管理自己的日记。</p>
            </div>
            <div v-if="currentUser" class="form-grid">
              <div class="ai-diary-box full-span">
                <div class="ai-diary-box__header">
                  <div>
                    <p>AI Diary</p>
                    <h4>AI 日记生成</h4>
                  </div>
                  <button class="primary-btn" :disabled="aiDiaryGenerating" @click="generateAiDiary">
                    {{ aiDiaryGenerating ? '生成中' : '生成草稿' }}
                  </button>
                </div>
                <div class="form-grid compact-fields">
                  <label>
                    <span>内容主题</span>
                    <input v-model="aiDiaryForm.topic" class="text-input" placeholder="如 北京胡同半日游 / 沙河校区春日散步" />
                  </label>
                  <label>
                    <span>目标受众</span>
                    <input v-model="aiDiaryForm.targetAudience" class="text-input" placeholder="亲子游客 / 大学生 / 摄影爱好者" />
                  </label>
                  <label>
                    <span>内容语气</span>
                    <select v-model="aiDiaryForm.tone">
                      <option>轻松治愈</option>
                      <option>专业攻略</option>
                      <option>小红书种草</option>
                      <option>朋友圈随笔</option>
                      <option>幽默活泼</option>
                    </select>
                  </label>
                  <label>
                    <span>发布场景</span>
                    <select v-model="aiDiaryForm.publishScenario">
                      <option>小红书</option>
                      <option>微信公众号</option>
                      <option>朋友圈</option>
                      <option>旅游社区</option>
                      <option>个人博客</option>
                    </select>
                  </label>
                  <label>
                    <span>配图数量</span>
                    <input v-model.number="aiDiaryForm.imageCount" class="text-input" type="number" min="0" max="8" />
                  </label>
                </div>
                <div v-if="generatedAiDraft" class="ai-draft-preview">
                  <img v-if="generatedAiDraft.coverImageUrl" :src="generatedAiDraft.coverImageUrl" :alt="generatedAiDraft.title" />
                  <div>
                    <strong>{{ generatedAiDraft.title }}</strong>
                    <span>{{ generatedAiDraft.summary }}</span>
                    <div class="tag-row">
                      <span v-for="tag in generatedAiDraft.tags || []" :key="tag" class="tag">{{ tag }}</span>
                    </div>
                    <button class="ghost-btn" @click="applyAiDraft">同步到发布内容</button>
                  </div>
                </div>
              </div>
              <label>
                <span>标题</span>
                <input v-model="diaryForm.title" class="text-input" placeholder="输入日记标题" />
              </label>
              <label>
                <span>具体地点</span>
                <input v-model="diaryForm.destination" class="text-input" placeholder="如 故宫博物院 / 颐和园 / 北京邮电大学沙河校区" />
              </label>
              <label>
                <span>城市</span>
                <input v-model="diaryForm.city" class="text-input" placeholder="如 北京 / 上海 / 成都" />
              </label>
              <label class="full-span">
                <span>兴趣标签</span>
                <input v-model="diaryForm.interestsText" class="text-input" placeholder="摄影, 建筑, 美食" />
              </label>
              <label class="full-span">
                <span>图片 / 视频链接</span>
                <textarea
                  v-model="diaryForm.mediaText"
                  rows="3"
                  class="text-area compact"
                  placeholder="每行一个图片或视频链接，支持 .jpg/.png/.mp4，也可用英文逗号分隔"
                ></textarea>
              </label>
              <div v-if="generatedAiDraft" class="ai-editor full-span">
                <div class="ai-editor__header">
                  <div>
                    <p>Draft Editor</p>
                    <h4>逐段编辑 AI 日记</h4>
                  </div>
                  <button class="ghost-btn" @click="applyAiDraft">同步草稿到正文</button>
                </div>

                <section class="ai-cover-editor">
                  <div class="ai-cover-editor__media">
                    <img v-if="generatedAiDraft.coverImageUrl" :src="generatedAiDraft.coverImageUrl" :alt="generatedAiDraft.title" />
                    <div v-else class="cover-placeholder">封面图</div>
                  </div>
                  <div class="ai-cover-editor__fields">
                    <label>
                      <span>封面概括文字</span>
                      <input v-model="generatedAiDraft.summary" class="text-input" placeholder="用一句话概括这篇日记" @input="applyAiDraft" />
                    </label>
                    <label>
                      <span>封面图提示词</span>
                      <textarea
                        v-model="generatedAiDraft.coverImagePrompt"
                        rows="3"
                        class="text-area compact"
                        placeholder="例如：纯文字旅行封面，标题概括沙河校区春日散步，清爽留白，适合日记首图"
                      ></textarea>
                    </label>
                    <button class="ghost-btn" :disabled="imageRegenerating === 'cover'" @click="regenerateDraftImage('cover')">
                      {{ imageRegenerating === 'cover' ? '生成中' : '重新生成封面' }}
                    </button>
                  </div>
                </section>

                <article
                  v-for="(paragraph, index) in generatedAiDraft.paragraphs || []"
                  :key="`paragraph-${index}`"
                  class="ai-paragraph-editor"
                >
                  <div class="ai-paragraph-editor__media">
                    <img v-if="paragraph.imageUrl" :src="paragraph.imageUrl" :alt="paragraph.heading || diaryForm.title" />
                    <div v-else class="cover-placeholder">配图</div>
                  </div>
                  <div class="ai-paragraph-editor__fields">
                    <label>
                      <span>段落小标题</span>
                      <input v-model="paragraph.heading" class="text-input" @input="applyAiDraft" />
                    </label>
                    <label>
                      <span>段落正文</span>
                      <textarea v-model="paragraph.text" rows="5" class="text-area compact" @input="applyAiDraft"></textarea>
                    </label>
                    <label>
                      <span>配图提示词</span>
                      <textarea v-model="paragraph.imagePrompt" rows="3" class="text-area compact"></textarea>
                    </label>
                    <button class="ghost-btn" :disabled="imageRegenerating === `paragraph-${index}`" @click="regenerateDraftImage('paragraph', index)">
                      {{ imageRegenerating === `paragraph-${index}` ? '生成中' : '重新生成配图' }}
                    </button>
                  </div>
                </article>
              </div>
              <label v-else class="full-span">
                <span>正文</span>
                <textarea v-model="diaryForm.content" rows="8" class="text-area" placeholder="记录路线、体验、美食和拍照心得"></textarea>
              </label>
            </div>
            <div v-else class="empty-state">用户未登录，当前只开放浏览功能。</div>
            <div class="action-row">
              <button class="primary-btn" :disabled="!currentUser" @click="submitDiary">{{ diaryForm.id ? '保存修改' : '发布日记' }}</button>
              <button class="ghost-btn" @click="resetDiaryForm">清空表单</button>
              <button class="ghost-btn" @click="diaryView = 'mine'">查看我的日记</button>
            </div>
          </div>
          <div v-if="showComposeTips" class="panel compose-tips">
            <div class="panel-header">
              <h3>关联导航建议</h3>
              <button class="ghost-btn" @click="showComposeTips = false">关闭</button>
            </div>
            <p>为了让日记能跳到准确地点，目的地请填写真实 POI 名称，例如“故宫博物院”“天坛公园”“北京邮电大学沙河校区”。</p>
            <p>发布后点击日记卡片里的“查看推荐导航”，系统会用“城市 + 具体地点”调用高德搜索，并在地图上自动选中最匹配地点。</p>
          </div>
        </div>

        <div v-else class="section-stack">
          <div class="panel">
            <div class="panel-header">
              <h3>我的日记列表</h3>
              <button class="ghost-btn" @click="openDiaryComposer()">写新日记</button>
            </div>
            <div v-if="currentUser && myDiaries.length" class="diary-masonry compact">
              <DiaryCard
                v-for="diary in myDiaries"
                :key="diary.id"
                :diary="diary"
                :is-mine="true"
                :show-actions="true"
                :show-navigate-action="true"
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
        <div v-if="!currentUser" class="auth-scene">
          <div class="auth-showcase">
            <p class="eyebrow">Account Gateway</p>
            <h2>登录后，旅行数据才真正属于你。</h2>
            <p>发布日记、管理路线、同步兴趣标签和评分记录，都从这里开始。你也可以先返回其他页面继续游客浏览。</p>
            <div class="showcase-orbit">
              <span>景点推荐</span>
              <span>日记评分</span>
              <span>路线收藏</span>
            </div>
            <div class="showcase-stats">
              <div>
                <strong>200+</strong>
                <span>景点/高校数据</span>
              </div>
              <div>
                <strong>TopK</strong>
                <span>推荐排序算法</span>
              </div>
              <div>
                <strong>AMap</strong>
                <span>真实地图导航</span>
              </div>
            </div>
          </div>

          <div class="auth-card">
            <div class="auth-card__header">
              <div>
                <p>{{ authMode === 'login' ? 'Welcome Back' : 'Create Account' }}</p>
                <h3>{{ authMode === 'login' ? '登录账号' : '注册新用户' }}</h3>
              </div>
              <button class="ghost-btn small" @click="switchSection('travel')">先去浏览</button>
            </div>
            <div class="auth-switch">
              <button :class="{ active: authMode === 'login' }" @click="authMode = 'login'">登录</button>
              <button :class="{ active: authMode === 'register' }" @click="authMode = 'register'">注册</button>
            </div>

            <div v-if="authMode === 'login'" class="auth-form">
              <label>
                <span>用户名</span>
                <input v-model="loginForm.username" class="text-input" placeholder="输入用户名" @keyup.enter="login" />
              </label>
              <label>
                <span>密码</span>
                <input v-model="loginForm.password" type="password" class="text-input" placeholder="输入密码" @keyup.enter="login" />
              </label>
              <button class="primary-btn full" :disabled="authLoading" @click="login">{{ authLoading ? '登录中' : '登录进入系统' }}</button>
            </div>

            <div v-else class="auth-form register">
              <label>
                <span>用户名</span>
                <input v-model="registerForm.username" class="text-input" placeholder="不少于 3 个字符" />
              </label>
              <label>
                <span>昵称</span>
                <input v-model="registerForm.displayName" class="text-input" placeholder="用于日记作者展示" />
              </label>
              <label>
                <span>密码</span>
                <input v-model="registerForm.password" type="password" class="text-input" placeholder="不少于 6 位" />
              </label>
              <label>
                <span>确认密码</span>
                <input v-model="registerForm.confirmPassword" type="password" class="text-input" placeholder="再次输入密码" @keyup.enter="register" />
              </label>
              <label class="full-span">
                <span>邮箱</span>
                <input v-model="registerForm.email" class="text-input" placeholder="如 tour@example.com" />
              </label>
              <label class="full-span">
                <span>兴趣标签</span>
                <input v-model="registerForm.interestsText" class="text-input" placeholder="摄影, 美食, 建筑" />
              </label>
              <div class="action-row full-span">
                <button class="primary-btn" :disabled="authLoading" @click="register">{{ authLoading ? '提交中' : '注册并登录' }}</button>
                <button class="ghost-btn" @click="resetAuthForms">清空</button>
              </div>
            </div>
          </div>
        </div>

        <div v-else class="profile-layout">
          <div class="panel profile-overview-card">
            <div class="profile-avatar">{{ currentUser.displayName.slice(0, 1).toUpperCase() }}</div>
            <div class="profile-overview-body">
              <p>Signed In</p>
              <h3>{{ currentUser.displayName }}</h3>
              <span>{{ currentUserRoleLabel }} · {{ currentUser.email }}</span>
              <div class="tag-row">
                <span v-for="tag in currentUser.interests" :key="tag" class="tag">{{ tag }}</span>
              </div>
            </div>
            <button class="ghost-btn danger" @click="logout">退出登录</button>
          </div>

          <div class="panel">
            <div class="panel-header">
              <div>
                <p>Profile</p>
                <h3>个人资料</h3>
              </div>
              <p>更新后会同步左侧用户卡片和本地登录信息。</p>
            </div>
            <div class="form-grid">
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
          </div>
        </div>
      </section>

      <div v-if="message" class="toast">{{ message }}</div>
      <DiaryDetailModal
        v-if="selectedDiary"
        :diary="selectedDiary"
        :compression="selectedDiaryCompression"
        :show-navigate-action="true"
        @close="selectedDiary = null"
        @navigate="openDiaryDestination"
        @rate="rateDiary"
      />
    </main>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import AmapPanel from './components/AmapPanel.vue'
import DiaryCard from './components/DiaryCard.vue'
import DiaryDetailModal from './components/DiaryDetailModal.vue'
import InternalAmapPanel from './components/InternalAmapPanel.vue'
import IndoorMapPanel from './components/IndoorMapPanel.vue'
import { api } from './services/api'

const navItems = [
  { key: 'travel', label: '宏观导航', desc: '真实地图与路线' },
  { key: 'internal', label: '内部导航', desc: '北邮沙河校区' },
  { key: 'diary', label: '日记中心', desc: '发布与管理' },
  { key: 'users', label: '用户中心', desc: '登录与资料' }
]

const currentSection = ref('travel')
const authMode = ref('login')
const message = ref('')
const city = ref('北京')
const keyword = ref('热门景点')
const travelInterest = ref('')
const travelCategory = ref('')
const travelOrderBy = ref('popularity')
const travelView = ref('list')
const travelQuery = reactive({
  city: '北京',
  keyword: '热门景点',
  interest: '',
  category: '',
  orderBy: 'popularity'
})
const amapConfig = ref(null)
const scenicPlaces = ref([])
const rankedTravelList = ref([])
const selectedPlace = ref(null)
const selectedRecommendation = ref(null)
const foods = ref([])
const rankedFoods = ref([])
const route = ref(null)
const originId = ref('')
const destinationId = ref('')
const loading = ref(false)
const foodLoading = ref(false)
const foodQuery = ref('')
const foodCuisine = ref('')
const foodOrderBy = ref('rating')
const routing = ref(false)
const aiDiaryGenerating = ref(false)
const imageRegenerating = ref('')
const internalLoading = ref(false)
const internalRouting = ref(false)
const internalNearbyLoading = ref(false)
const internalSite = ref(null)
const internalMap = ref({})
const internalRoute = ref(null)
const internalNearby = ref([])
const internalFacilityCategory = ref('')
const indoorMode = ref(false)
const indoorLoading = ref(false)
const indoorRouting = ref(false)
const indoorBuildings = ref([])
const selectedIndoorBuildingId = ref('')
const indoorMap = ref({})
const indoorRoute = ref(null)

const internalResolveForm = reactive({
  name: '北京邮电大学沙河校区',
  city: '北京',
  lat: 40.15608,
  lon: 116.28333
})

const internalRouteForm = reactive({
  startNodeId: '',
  targetNodeId: '',
  viaNodeId: '',
  viaNodeIds: [],
  strategy: 'distance',
  mode: 'walking',
  algorithm: 'astar',
  returnToStart: false
})

const indoorRouteForm = reactive({
  startNodeId: '',
  targetNodeId: '',
  strategy: 'time'
})

const diaryQuery = ref('')
const diaryExactTitle = ref('')
const diaryDestinationQuery = ref('')
const diaryInterest = ref('')
const diaryOrderBy = ref('popularity')
const diarySearchMode = ref('recommend')
const diaryView = ref('feed')
const selectedDiaryRegion = ref('')
const diaryList = ref([])
const currentUser = ref(loadStoredUser())
const previousDisplayNames = ref(loadStoredDisplayNames())
const selectedDiary = ref(null)
const selectedDiaryCompression = ref(null)
const generatedAiDraft = ref(null)
const showComposeTips = ref(true)

const diaryForm = reactive({
  id: '',
  title: '',
  city: '',
  destination: '',
  content: '',
  interestsText: '',
  mediaText: '',
  media: []
})

const aiDiaryForm = reactive({
  topic: '',
  targetAudience: '',
  tone: '轻松治愈',
  publishScenario: '小红书',
  imageCount: 3
})

const authLoading = ref(false)
const loginForm = reactive({
  username: '',
  password: ''
})
const registerForm = reactive({
  username: '',
  password: '',
  confirmPassword: '',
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

const configWarning = computed(() => {
  if (!amapConfig.value) return ''
  if (!amapConfig.value.jsApiKey && !amapConfig.value.webServiceReady) {
    return '请配置 AMAP_JS_API_KEY 和 AMAP_WEB_SERVICE_KEY 环境变量后启动后端。'
  }
  if (!amapConfig.value.jsApiKey) return '地图展示需要配置 AMAP_JS_API_KEY。'
  if (!amapConfig.value.webServiceReady) return '真实地点搜索与路线规划需要配置 AMAP_WEB_SERVICE_KEY。'
  return ''
})

const currentSectionTitle = computed(() => navItems.find((item) => item.key === currentSection.value)?.label || '智能旅行')
const currentUserRoleLabel = computed(() => {
  if (!currentUser.value) return '游客'
  return currentUser.value.role === '游客' ? '已登录用户' : currentUser.value.role
})

const originPlace = computed(() => findPlace(originId.value))
const destinationPlace = computed(() => findPlace(destinationId.value))
const canRoute = computed(() => originPlace.value && destinationPlace.value && originId.value !== destinationId.value)
const rankedTravelPlaces = computed(() => rankedTravelList.value)
const travelOrderLabel = computed(() => {
  if (travelQuery.orderBy === 'rating') return '评价优先'
  if (travelQuery.orderBy === 'interest') return '兴趣匹配优先'
  return '旅游热度优先'
})
const foodCuisineOptions = computed(() =>
  [...new Set(foods.value.map((food) => foodCuisineOf(food)).filter(Boolean))].sort((a, b) => a.localeCompare(b, 'zh-CN'))
)
const filteredFoodCount = computed(() => filterFoods(foods.value).length)
const foodOrderLabel = computed(() => {
  if (foodOrderBy.value === 'popularity') return '按热度排序'
  if (foodOrderBy.value === 'distance') return '按距离排序'
  return '按评价排序'
})
const mapPlaces = computed(() => {
  const merged = selectedRecommendation.value ? [selectedRecommendation.value] : [...rankedTravelPlaces.value]
  rankedFoods.value.slice(0, 10).forEach((food) => {
    if (!merged.some((item) => item.id === food.id)) merged.push(food)
  })
  return merged
})
const diaryRegions = computed(() =>
  [...new Set(diaryList.value.map((item) => item.destination).filter(Boolean))].sort((a, b) => a.localeCompare(b, 'zh-CN'))
)
const diarySearchModeLabel = computed(() => {
  if (diarySearchMode.value === 'destination') return '目的地查找'
  if (diarySearchMode.value === 'exact') return '标题精确查询'
  if (diarySearchMode.value === 'fulltext') return '全文检索'
  return '推荐排序'
})
const publicDiaryFeed = computed(() =>
  diaryList.value.filter((diary) => {
    const regionMatch = !selectedDiaryRegion.value || diary.destination === selectedDiaryRegion.value
    return regionMatch
  })
)
const myDiaries = computed(() => {
  if (!currentUser.value) return []
  const names = new Set([currentUser.value.displayName, ...previousDisplayNames.value].filter(Boolean))
  return diaryList.value.filter((diary) => names.has(diary.author))
})
const internalQuality = computed(() => internalSite.value?.quality || internalMap.value?.quality || {})
const internalNamedNodes = computed(() => {
  const nodes = internalMap.value.nodes || []
  return nodes
    .filter((node) => node.type !== 'junction')
    .slice(0, 160)
    .sort((a, b) => compareInternalNodeName(a.name, b.name))
})
const internalViaNodes = computed(() =>
  internalRouteForm.viaNodeIds
    .map((id) => internalNamedNodes.value.find((node) => node.id === id))
    .filter(Boolean)
)
const internalViaCandidates = computed(() =>
  internalNamedNodes.value.filter(
    (node) =>
      node.id !== internalRouteForm.startNodeId &&
      node.id !== internalRouteForm.targetNodeId &&
      !internalRouteForm.viaNodeIds.includes(node.id)
  )
)
const internalRouteNodeIds = computed(() => [
  internalRouteForm.startNodeId,
  ...internalRouteForm.viaNodeIds,
  internalRouteForm.targetNodeId
].filter(Boolean))
const internalFacilityCategories = computed(() =>
  [...new Set((internalMap.value.facilities || []).map((facility) => facility.category).filter(Boolean))].sort((a, b) => a.localeCompare(b, 'zh-CN'))
)
const canPlanInternalRoute = computed(() => internalSite.value?.canNavigate && internalRouteForm.startNodeId && internalRouteForm.targetNodeId)
const indoorNamedNodes = computed(() => {
  const nodes = indoorMap.value.nodes || []
  return nodes
    .filter((node) => node.type !== 'corridor')
    .sort((a, b) => a.floor - b.floor || compareInternalNodeName(a.name, b.name))
})
const canPlanIndoorRoute = computed(() => indoorMode.value && indoorRouteForm.startNodeId && indoorRouteForm.targetNodeId)

function loadStoredUser() {
  try {
    const raw = window.localStorage.getItem('tour-current-user')
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

function loadStoredDisplayNames() {
  try {
    const raw = window.localStorage.getItem('tour-display-name-history')
    return raw ? JSON.parse(raw) : []
  } catch {
    return []
  }
}

function persistDisplayNames(names) {
  window.localStorage.setItem('tour-display-name-history', JSON.stringify([...new Set(names.filter(Boolean))]))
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

function apiErrorMessage(error, fallback = '操作失败，请稍后重试') {
  if (error?.status === 400) return error.message || '请求参数有误'
  if (error?.status === 404) return error.message || fallback
  if (error?.status === 409) return error.message || '数据已存在'
  return error?.message || fallback
}

function flash(text) {
  message.value = text
  window.clearTimeout(flash.timer)
  flash.timer = window.setTimeout(() => {
    message.value = ''
  }, 2600)
}

async function switchSection(section) {
  currentSection.value = section
  if (section === 'internal' && !internalSite.value && !internalLoading.value) {
    resetInternalResolveForm()
    await resolveInternalSite()
  }
}

function goAuth(mode = 'login') {
  authMode.value = mode === 'profile' ? 'login' : mode
  currentSection.value = 'users'
}

function point(place) {
  return `${place.lon},${place.lat}`
}

function findPlace(id) {
  return [...scenicPlaces.value, ...foods.value].find((place) => place.id === id)
}

function compactAddress(place) {
  return [place.cityName, place.district, place.address].filter(Boolean).join(' · ') || '暂无地址'
}

function normalizeText(value = '') {
  return String(value || '').toLowerCase()
}

function placeText(place) {
  return `${place.name || ''} ${place.type || ''} ${place.address || ''} ${place.district || ''} ${place.businessArea || ''}`
}

function placeCategory(place) {
  const text = placeText(place)
  if (/大学|学院|学校|校区|高校|中学|小学/.test(text)) return '高校 / 学校'
  if (/博物馆|纪念馆|美术馆|科技馆|展览馆|图书馆/.test(text)) return '博物馆展馆'
  if (/公园|森林|湿地|湖|山|风景|自然|植物园/.test(text)) return '自然公园'
  return '旅游景点'
}

function activeTravelQuery(query = travelQuery) {
  return query
}

function placeMatchesCategory(place, query = activeTravelQuery()) {
  if (!query.category) return true
  const category = placeCategory(place)
  if (query.category === 'school') return category.includes('学校')
  if (query.category === 'museum') return category.includes('博物馆')
  if (query.category === 'nature') return category.includes('自然')
  return category === '旅游景点'
}

function stableNumber(place, salt = 0) {
  const text = `${place.id || ''}${place.name || ''}${place.address || ''}${salt}`
  let hash = 0
  for (let i = 0; i < text.length; i++) {
    hash = (hash * 31 + text.charCodeAt(i)) % 1000003
  }
  return hash
}

function placeRating(place) {
  const realRating = Number(place.userRating || place.rating || 0)
  if (realRating > 0) return Math.max(3.1, Math.min(5, Number(realRating.toFixed(1))))
  const value = 3.2 + (stableNumber(place, 17) % 18) / 10
  return Math.min(4.9, Number(value.toFixed(1)))
}

function placePopularity(place) {
  const text = placeText(place)
  let base = 35 + (stableNumber(place, 29) % 46)
  if (place.photos?.length) base += 6
  if (place.rating) base += Math.round((Number(place.rating) - 3.5) * 5)
  if (/故宫|长城|西湖|外滩|兵马俑|迪士尼|环球|黄山|泰山/.test(text)) base += 18
  if (/大学|学院|学校|校区/.test(text)) base += 4
  if (/公园|博物馆|古城|寺|山|湖/.test(text)) base += 7
  return Math.max(28, Math.min(98, Math.round(base)))
}

function placeInterestScore(place, query = activeTravelQuery()) {
  const interest = normalizeText(query.interest || query.keyword).trim()
  if (!interest) return 24 + (stableNumber(place, 41) % 52)
  const text = normalizeText(placeText(place))
  const tokens = interest.split(/\s+|、|，|,|和|与/).filter(Boolean)
  const matched = tokens.filter((token) => text.includes(token)).length
  const categoryBoost = placeCategory(place).includes('学校') && /校园|学校|高校|大学/.test(interest) ? 18 : 0
  const value = 22 + (stableNumber(place, 53) % 44) + matched * 18 + categoryBoost
  return Math.max(18, Math.min(96, value))
}

function travelScore(place, query = activeTravelQuery()) {
  if (!placeMatchesCategory(place, query)) return -Infinity
  const rating = placeRating(place) * 20
  const popularity = placePopularity(place)
  const interest = placeInterestScore(place, query)
  if (query.orderBy === 'rating') return rating * 10000 + popularity * 10 + interest
  if (query.orderBy === 'interest') return interest * 10000 + popularity * 10 + rating
  return popularity * 10000 + rating * 10 + interest
}

function topKPlaces(items, k, scoreFn) {
  const selected = []
  for (const item of items) {
    const score = scoreFn(item)
    if (!Number.isFinite(score)) continue
    const candidate = { item, score }
    if (selected.length < k) {
      selected.push(candidate)
      continue
    }
    let minIndex = 0
    for (let i = 1; i < selected.length; i++) {
      if (selected[i].score < selected[minIndex].score) minIndex = i
    }
    if (score > selected[minIndex].score) {
      selected[minIndex] = candidate
    }
  }
  return selected
    .sort((a, b) => b.score - a.score)
    .map((entry) => entry.item)
}

function placeImage(place) {
  if (place.photos?.length) return place.photos[0]
  const title = encodeURIComponent((place.name || '目的地').slice(0, 18))
  const category = placeCategory(place)
  const bg = category.includes('学校') ? 'dbeafe' : category.includes('自然') ? 'd9f99d' : category.includes('博物馆') ? 'fde68a' : 'fed7aa'
  const fg = category.includes('学校') ? '1d4ed8' : category.includes('自然') ? '3f6212' : category.includes('博物馆') ? '92400e' : '9a3412'
  return `data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='720' height='420'><rect width='720' height='420' fill='%23${bg}'/><circle cx='580' cy='82' r='110' fill='%23ffffff' opacity='.38'/><path d='M0 322 C150 260 250 340 388 282 C500 236 592 278 720 220 L720 420 L0 420 Z' fill='%23ffffff' opacity='.45'/><text x='54' y='214' fill='%23${fg}' font-size='42' font-family='Microsoft YaHei, Arial' font-weight='800'>${title}</text><text x='56' y='268' fill='%23${fg}' font-size='24' font-family='Microsoft YaHei, Arial'>${encodeURIComponent(category)}</text></svg>`
}

function placeSummary(place) {
  const category = placeCategory(place)
  const address = compactAddress(place)
  const score = formatScore(placeRating(place))
  if (category.includes('学校')) {
    return `${place.name} 是 ${travelQuery.city} 适合校园参观、建筑打卡和学术氛围体验的目的地，位置在 ${address}，综合评价 ${score}。`
  }
  if (category.includes('博物馆')) {
    return `${place.name} 适合展览参观、文化学习和亲子游览，位置在 ${address}，综合评价 ${score}。`
  }
  if (category.includes('自然')) {
    return `${place.name} 适合散步、拍照和放松游览，位置在 ${address}，综合评价 ${score}。`
  }
  return `${place.name} 是当前城市推荐旅游目的地，适合打卡、游览和路线规划，位置在 ${address}，综合评价 ${score}。`
}

function foodText(food) {
  return `${food.name || ''} ${food.type || ''} ${food.address || ''} ${food.businessArea || ''} ${food.district || ''}`
}

function foodCuisineOf(food) {
  const text = foodText(food)
  if (/火锅|串串|麻辣烫|冒菜/.test(text)) return '火锅川味'
  if (/川菜|麻辣|水煮|鱼香/.test(text)) return '川菜'
  if (/粤菜|广式|烧腊|茶餐厅|早茶/.test(text)) return '粤菜'
  if (/湘菜|剁椒|小炒/.test(text)) return '湘菜'
  if (/鲁菜|山东|饺子|面馆|拉面|牛肉面/.test(text)) return '面食简餐'
  if (/日料|寿司|拉面|居酒屋/.test(text)) return '日料'
  if (/韩餐|烤肉|部队锅|炸鸡/.test(text)) return '韩餐'
  if (/西餐|披萨|牛排|汉堡|咖啡/.test(text)) return '西餐咖啡'
  if (/奶茶|甜品|蛋糕|面包|烘焙/.test(text)) return '甜品饮品'
  if (/食堂|窗口|档口|餐厅|快餐/.test(text)) return '食堂快餐'
  return '本地美食'
}

function foodRating(food) {
  const realRating = Number(food.userRating || food.rating || 0)
  if (realRating > 0) return Math.max(3.0, Math.min(5, Number(realRating.toFixed(1))))
  const value = 3.1 + (stableNumber(food, 71) % 19) / 10
  return Math.min(4.9, Number(value.toFixed(1)))
}

function foodPopularity(food) {
  const text = foodText(food)
  let base = 30 + (stableNumber(food, 83) % 54)
  if (food.photos?.length) base += 5
  if (food.rating) base += Math.round((Number(food.rating) - 3.5) * 6)
  if (/老字号|网红|必吃|排队|热门|火锅|烤肉|咖啡|奶茶/.test(text)) base += 10
  if (food.cost) base += Number(food.cost) > 120 ? 2 : 6
  return Math.max(20, Math.min(98, Math.round(base)))
}

function foodDistance(food) {
  if (!selectedPlace.value || food.lat == null || food.lon == null) return 999999
  return distanceMeters(selectedPlace.value.lat, selectedPlace.value.lon, food.lat, food.lon)
}

function distanceMeters(lat1, lon1, lat2, lon2) {
  const earthRadius = 6371000
  const toRad = (value) => (Number(value) * Math.PI) / 180
  const dLat = toRad(lat2 - lat1)
  const dLon = toRad(lon2 - lon1)
  const a =
    Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2)
  return earthRadius * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
}

function foodDistanceText(food) {
  const distance = foodDistance(food)
  if (!Number.isFinite(distance) || distance > 99999) return '未知'
  return distance >= 1000 ? `${(distance / 1000).toFixed(1)}km` : `${Math.round(distance)}m`
}

function filterFoods(list) {
  const query = normalizeText(foodQuery.value.trim())
  return list.filter((food) => {
    const cuisine = foodCuisineOf(food)
    const cuisineMatch = !foodCuisine.value || cuisine === foodCuisine.value
    if (!cuisineMatch) return false
    if (!query) return true
    return fuzzyFoodScore(food, query) > 0
  })
}

function fuzzyFoodScore(food, query) {
  const haystack = normalizeText(`${food.name || ''} ${foodCuisineOf(food)} ${food.type || ''} ${food.address || ''} ${food.businessArea || ''}`)
  const tokens = query.split(/\s+|、|，|,|和|与/).filter(Boolean)
  if (!tokens.length) return 1
  let score = 0
  for (const token of tokens) {
    if (haystack.includes(token)) {
      score += token.length * 8
      continue
    }
    let cursor = 0
    let matched = 0
    for (const char of token) {
      const index = haystack.indexOf(char, cursor)
      if (index >= 0) {
        matched++
        cursor = index + 1
      }
    }
    if (matched >= Math.ceil(token.length * 0.6)) {
      score += matched * 3
    }
  }
  return score
}

function foodMatchHint(food) {
  const parts = [food.name, foodCuisineOf(food), food.businessArea, food.address].filter(Boolean)
  return parts.slice(0, 3).join(' / ')
}

function foodScore(food) {
  const rating = foodRating(food) * 20
  const popularity = foodPopularity(food)
  const distanceScore = Math.max(0, 100 - foodDistance(food) / 30)
  const fuzzy = foodQuery.value.trim() ? fuzzyFoodScore(food, normalizeText(foodQuery.value.trim())) : 0
  if (foodOrderBy.value === 'popularity') return popularity * 10000 + rating * 10 + distanceScore + fuzzy
  if (foodOrderBy.value === 'distance') return distanceScore * 10000 + rating * 10 + popularity + fuzzy
  return rating * 10000 + popularity * 10 + distanceScore + fuzzy
}

function applyFoodRecommendation() {
  rankedFoods.value = topKPlaces(filterFoods(foods.value), 10, foodScore)
}

function guessDiaryCity(diary) {
  const text = `${diary.destination || ''} ${diary.title || ''} ${diary.content || ''}`
  const cities = ['北京', '上海', '广州', '深圳', '成都', '杭州', '南京', '西安', '重庆', '武汉', '苏州', '天津']
  return cities.find((item) => text.includes(item)) || city.value || '北京'
}

function diaryNavigationKeyword(diary) {
  const destination = (diary.destination || '').trim()
  if (destination) return destination
  return (diary.title || '').replace(/旅行|日记|打卡|路线|体验|记录/g, '').trim() || diary.title
}

function placeMatchScore(place, query) {
  const name = place.name || ''
  const address = `${place.address || ''}${place.district || ''}${place.cityName || ''}`
  let score = 0
  if (name === query) score += 100
  if (name.includes(query) || query.includes(name)) score += 45
  for (const token of query.split(/\s+|、|，|,|和|与/).filter(Boolean)) {
    if (name.includes(token)) score += 18
    if (address.includes(token)) score += 6
  }
  return score
}

function selectBestPlaceForDiary(diary, places) {
  const query = diaryNavigationKeyword(diary)
  return [...places].sort((a, b) => placeMatchScore(b, query) - placeMatchScore(a, query))[0] || null
}

function formatDistance(value) {
  const distance = Number(value || 0)
  return distance >= 1000 ? `${(distance / 1000).toFixed(2)} km` : `${Math.round(distance)} m`
}

function formatDuration(value) {
  const minutes = Math.max(1, Math.round(Number(value || 0) / 60))
  return `${minutes} 分钟`
}

function formatScore(value) {
  return value == null ? '暂无' : Number(value).toFixed(1)
}

function compareInternalNodeName(a, b) {
  return a.localeCompare(b, 'zh-CN-u-co-pinyin', { numeric: true, sensitivity: 'base' })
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
  profileForm.interestsText = (currentUser.value.interests || []).join(', ')
  profileForm.bio = currentUser.value.bio || ''
}

async function bootstrap() {
  amapConfig.value = await api.amapConfig()
  syncCurrentUserForms()
  await Promise.all([loadScenicPlaces(), loadDiaryRecommendations(), loadIndoorBuildings()])
}

async function loadScenicPlaces() {
  loading.value = true
  route.value = null
  travelView.value = 'list'
  const nextQuery = {
    city: city.value.trim() || '北京',
    keyword: keyword.value.trim() || '热门景点',
    interest: travelInterest.value.trim(),
    category: travelCategory.value,
    orderBy: travelOrderBy.value
  }
  try {
    const places = await loadTravelRecommendationPool(nextQuery)
    const nextPlaces = dedupePlaces(places)
    const nextRanking = topKPlaces(nextPlaces, 10, (place) => travelScore(place, nextQuery))
    Object.assign(travelQuery, nextQuery)
    scenicPlaces.value = nextPlaces
    rankedTravelList.value = nextRanking
    selectedRecommendation.value = nextRanking[0] || nextPlaces[0] || null
    selectedPlace.value = selectedRecommendation.value
    originId.value = ''
    destinationId.value = selectedRecommendation.value?.id || ''
    foods.value = []
    rankedFoods.value = []
    if (selectedPlace.value) {
      flash(`已生成 ${travelQuery.city} 推荐榜，候选地点 ${scenicPlaces.value.length} 个`)
    } else {
      flash('没有找到相关地点，请换一个关键词')
    }
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '地点搜索失败'))
  } finally {
    loading.value = false
  }
}

async function loadTravelRecommendationPool(query) {
  const baseKeyword = query.keyword || '热门景点'
  const tasks = []
  if (query.category !== 'school') {
    tasks.push(api.amapScenic(baseKeyword, query.city, 25))
  }
  if (!query.category || query.category === 'school') {
    tasks.push(api.amapPlaces('大学 高校 学校', query.city, '', 25))
  }
  if (query.category === 'museum') {
    tasks.push(api.amapPlaces('博物馆 展览馆 科技馆', query.city, '', 25))
  }
  if (query.category === 'nature') {
    tasks.push(api.amapPlaces('公园 风景区 自然景区', query.city, '', 25))
  }
  if (query.interest) {
    tasks.push(api.amapPlaces(query.interest, query.city, '', 20))
  }
  const settled = await Promise.allSettled(tasks)
  return settled.flatMap((result) => (result.status === 'fulfilled' ? result.value : []))
}

function dedupePlaces(places) {
  const map = new Map()
  places.forEach((place) => {
    if (!place?.id && !place?.name) return
    const key = place.id || `${place.name}-${place.lon}-${place.lat}`
    if (!map.has(key)) {
      map.set(key, place)
    } else {
      const current = map.get(key)
      map.set(key, {
        ...current,
        ...place,
        photos: current.photos?.length ? current.photos : place.photos
      })
    }
  })
  return [...map.values()]
}

async function searchDiaryLinkedPlaces(diary) {
  const targetCity = guessDiaryCity(diary)
  const targetKeyword = diaryNavigationKeyword(diary)
  city.value = targetCity
  keyword.value = targetKeyword
  loading.value = true
  route.value = null
  travelView.value = 'detail'
  try {
    const places = await Promise.allSettled([
      api.amapScenic(targetKeyword, targetCity, 15),
      api.amapPlaces(targetKeyword, targetCity, '', 15)
    ])
    scenicPlaces.value = dedupePlaces(places.flatMap((result) => (result.status === 'fulfilled' ? result.value : [])))
    rankedTravelList.value = scenicPlaces.value.slice(0, 10)
    const best = selectBestPlaceForDiary(diary, scenicPlaces.value)
    selectedPlace.value = best || scenicPlaces.value[0] || null
    selectedRecommendation.value = selectedPlace.value
    destinationId.value = selectedPlace.value?.id || ''
    originId.value = scenicPlaces.value.find((item) => item.id !== destinationId.value)?.id || ''
    foods.value = []
    rankedFoods.value = []
    if (selectedPlace.value) {
      await loadFoods()
      flash(`已跳转到宏观导航：${selectedPlace.value.name}`)
    } else {
      travelView.value = 'list'
      flash(`没有找到与“${targetKeyword}”匹配的高德地点`)
    }
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '日记关联导航失败'))
  } finally {
    loading.value = false
  }
}

async function selectPlace(place) {
  selectedPlace.value = place
  selectedRecommendation.value = place
  if (scenicPlaces.value.some((item) => item.id === place.id)) {
    if (!originId.value) originId.value = place.id
  }
  await loadFoods()
}

async function openTravelDetail(place) {
  travelView.value = 'detail'
  selectedRecommendation.value = place
  selectedPlace.value = place
  destinationId.value = place.id
  route.value = null
  foods.value = []
  rankedFoods.value = []
  await loadFoods()
}

function backToTravelList() {
  travelView.value = 'list'
  route.value = null
}

function setRoutePoint(type, place) {
  if (type === 'origin') {
    originId.value = place.id
  } else {
    destinationId.value = place.id
  }
  selectedPlace.value = place
  if (scenicPlaces.value.some((item) => item.id === place.id)) {
    selectedRecommendation.value = place
  }
  route.value = null
  flash(`已将 ${place.name} 设为${type === 'origin' ? '起点' : '终点'}`)
}

async function enterInternalNavigation(place) {
  selectedPlace.value = place
  resetInternalResolveForm(place)
  currentSection.value = 'internal'
  await resolveInternalSite()
}

async function resolveInternalSite() {
  if (!internalResolveForm.name.trim() || !internalResolveForm.lat || !internalResolveForm.lon) {
    flash('请先提供景点名称和中心坐标')
    return
  }
  internalLoading.value = true
  internalRoute.value = null
  internalNearby.value = []
  try {
    internalSite.value = await api.resolveInternalSite({
      name: internalResolveForm.name.trim(),
      city: internalResolveForm.city || city.value,
      lat: Number(internalResolveForm.lat),
      lon: Number(internalResolveForm.lon),
      source: 'builtin'
    })
    await loadInternalMap()
    if (internalSite.value.status === 'ready') {
      flash(`内部地图已加载：${internalResolveForm.name}`)
    } else {
      flash('校区内部地图暂不可导航，请查看数据状态')
    }
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '内部地图构建失败'))
  } finally {
    internalLoading.value = false
  }
}

function resetInternalResolveForm(place = null) {
  if (place?.lat && place?.lon) {
    internalResolveForm.name = `${place.name}内部导航`
    internalResolveForm.city = '北京'
    internalResolveForm.lat = 40.158009
    internalResolveForm.lon = 116.290663
    return
  }
  internalResolveForm.name = '北京邮电大学沙河校区内部导航'
  internalResolveForm.city = '北京'
  internalResolveForm.lat = 40.158009
  internalResolveForm.lon = 116.290663
}

async function loadInternalMap() {
  if (!internalSite.value?.siteId) return
  internalMap.value = await api.internalMap(internalSite.value.siteId)
  const firstNamed = internalNamedNodes.value[0]
  const secondNamed = internalNamedNodes.value.find((node) => node.id !== firstNamed?.id)
  const nodeIds = new Set(internalNamedNodes.value.map((node) => node.id))
  internalRouteForm.startNodeId = nodeIds.has(internalRouteForm.startNodeId) ? internalRouteForm.startNodeId : firstNamed?.id || ''
  internalRouteForm.targetNodeId = nodeIds.has(internalRouteForm.targetNodeId) ? internalRouteForm.targetNodeId : secondNamed?.id || ''
  internalRouteForm.viaNodeIds = internalRouteForm.viaNodeIds.filter((id) => nodeIds.has(id))
  internalRouteForm.viaNodeId = ''
}

async function loadIndoorBuildings() {
  try {
    indoorBuildings.value = await api.indoorBuildings()
    selectedIndoorBuildingId.value = indoorBuildings.value[0]?.buildingId || ''
  } catch (error) {
    console.error(error)
  }
}

async function enterIndoorNavigation() {
  if (!selectedIndoorBuildingId.value) return
  indoorLoading.value = true
  indoorMode.value = true
  indoorRoute.value = null
  internalRoute.value = null
  try {
    indoorMap.value = await api.indoorMap(selectedIndoorBuildingId.value)
    const entrance = indoorNamedNodes.value.find((node) => node.type === 'entrance')
    const elevator = indoorNamedNodes.value.find((node) => node.type === 'elevator' && node.floor === 1)
    const targetRoom = indoorNamedNodes.value.find((node) => node.name.includes('301')) || indoorNamedNodes.value.find((node) => node.type === 'room')
    indoorRouteForm.startNodeId = entrance?.id || indoorNamedNodes.value[0]?.id || ''
    indoorRouteForm.targetNodeId = targetRoom?.id || elevator?.id || indoorNamedNodes.value[1]?.id || ''
    flash(`已进入 ${indoorMap.value.building?.name || '教学楼'} 室内导航`)
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '室内地图加载失败'))
  } finally {
    indoorLoading.value = false
  }
}

function exitIndoorNavigation() {
  indoorMode.value = false
  indoorRoute.value = null
}

async function planIndoorRoute() {
  if (!canPlanIndoorRoute.value) {
    flash('请选择室内起点和终点')
    return
  }
  indoorRouting.value = true
  try {
    indoorRoute.value = await api.indoorRoute(selectedIndoorBuildingId.value, {
      startNodeId: indoorRouteForm.startNodeId,
      targetNodeId: indoorRouteForm.targetNodeId,
      strategy: indoorRouteForm.strategy
    })
    flash('室内路线已规划')
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '室内路线规划失败'))
  } finally {
    indoorRouting.value = false
  }
}

function addInternalViaNode() {
  if (!internalRouteForm.viaNodeId || internalRouteForm.viaNodeIds.includes(internalRouteForm.viaNodeId)) return
  internalRouteForm.viaNodeIds.push(internalRouteForm.viaNodeId)
  internalRouteForm.viaNodeId = ''
}

function removeInternalViaNode(nodeId) {
  internalRouteForm.viaNodeIds = internalRouteForm.viaNodeIds.filter((id) => id !== nodeId)
}

function selectInternalNode(node) {
  if (!node?.id) return
  if (!internalRouteForm.startNodeId) {
    internalRouteForm.startNodeId = node.id
  } else {
    internalRouteForm.targetNodeId = node.id
  }
  flash(`已选择校内地点：${node.name}`)
}

async function planInternalRoute() {
  if (!canPlanInternalRoute.value) {
    flash('请先构建可导航的内部地图并选择起终点')
    return
  }
  internalRouting.value = true
  try {
    internalRoute.value = await api.internalRoute(internalSite.value.siteId, {
      startNodeId: internalRouteForm.startNodeId,
      targetNodeIds: [...internalRouteForm.viaNodeIds, internalRouteForm.targetNodeId],
      returnToStart: internalRouteForm.returnToStart,
      strategy: internalRouteForm.strategy,
      mode: internalRouteForm.mode,
      algorithm: internalRouteForm.algorithm
    })
    flash('内部路线已规划')
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '内部路线规划失败'))
  } finally {
    internalRouting.value = false
  }
}

async function loadInternalNearby() {
  if (!internalSite.value?.siteId || !internalRouteForm.startNodeId) return
  internalNearbyLoading.value = true
  try {
    internalNearby.value = await api.internalNearby(
      internalSite.value.siteId,
      internalRouteForm.startNodeId,
      internalFacilityCategory.value,
      '',
      10
    )
    flash('附近设施已按内部路网距离排序')
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '附近设施查询失败'))
  } finally {
    internalNearbyLoading.value = false
  }
}

async function loadFoods() {
  if (!selectedPlace.value) return
  foodLoading.value = true
  try {
    foods.value = await api.amapFoods('美食', selectedPlace.value.cityName || travelQuery.city || city.value, point(selectedPlace.value), 25)
    applyFoodRecommendation()
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '美食加载失败'))
  } finally {
    foodLoading.value = false
  }
}

async function planRoute() {
  if (!canRoute.value) {
    flash('请先选择不同的起点和终点')
    return
  }
  routing.value = true
  try {
    route.value = await api.amapWalkingRoute(point(originPlace.value), point(destinationPlace.value))
    selectedPlace.value = destinationPlace.value
    flash(`已规划：${originPlace.value.name} 到 ${destinationPlace.value.name}`)
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '路线规划失败'))
  } finally {
    routing.value = false
  }
}

async function rateFood(food, score) {
  try {
    const summary = await api.rateAmapFood({
      placeId: food.id,
      placeName: food.name,
      score
    })
    foods.value = foods.value.map((item) =>
      item.id === food.id ? { ...item, userRating: summary.userRating, userRatingCount: summary.userRatingCount } : item
    )
    applyFoodRecommendation()
    flash(`已为 ${food.name} 评分 ${score} 分`)
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '评分失败'))
  }
}

async function loadDiaryList() {
  const result = await api.listDiaries('', diaryOrderBy.value)
  diaryList.value = result.items
}

async function loadDiaryRecommendations() {
  try {
    diarySearchMode.value = 'recommend'
    diaryList.value = await api.recommendDiaries(diaryInterest.value, diaryOrderBy.value, 10)
    flash('已按热度、评价和个人兴趣生成日记推荐')
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '日记推荐失败'))
  }
}

async function refreshDiaryByMode() {
  if (diarySearchMode.value === 'destination') {
    await searchDiariesByDestination()
  } else if (diarySearchMode.value === 'fulltext') {
    await searchDiaryList()
  } else if (diarySearchMode.value === 'exact') {
    await searchDiaryExactTitle()
  } else {
    await loadDiaryRecommendations()
  }
}

async function searchDiariesByDestination() {
  try {
    diarySearchMode.value = 'destination'
    const result = await api.listDiaries(diaryDestinationQuery.value, diaryOrderBy.value)
    diaryList.value = result.items
    flash(`已查找 ${result.total} 篇目的地相关日记`)
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '目的地日记查询失败'))
  }
}

async function searchDiaryExactTitle() {
  if (!diaryExactTitle.value.trim()) {
    flash('请输入完整日记标题')
    return
  }
  try {
    diarySearchMode.value = 'exact'
    const diary = await api.exactDiary(diaryExactTitle.value.trim())
    diaryList.value = diary ? [diary] : []
    flash(diary ? '已通过标题索引找到日记' : '没有找到该标题')
  } catch (error) {
    if (error.status === 404) {
      diaryList.value = []
      flash('没有找到该标题')
      return
    }
    console.error(error)
    flash(apiErrorMessage(error, '标题精确查询失败'))
  }
}

async function searchDiaryList() {
  if (!diaryQuery.value.trim()) {
    await loadDiaryList()
    return
  }
  diarySearchMode.value = 'fulltext'
  const result = await api.searchDiaries(diaryQuery.value)
  diaryList.value = result.items
}

async function generateAiDiary() {
  if (!currentUser.value) {
    flash('请先登录后再使用 AI 日记')
    currentSection.value = 'users'
    return
  }
  if (!aiDiaryForm.topic.trim() || !aiDiaryForm.targetAudience.trim()) {
    flash('请填写内容主题和目标受众')
    return
  }
  aiDiaryGenerating.value = true
  try {
    generatedAiDraft.value = await api.generateAiDiary({
      topic: `${aiDiaryForm.topic.trim()}。请一定生成一张封面图，封面可以采用纯文字版式，文字需概括整篇日记内容。`,
      targetAudience: aiDiaryForm.targetAudience.trim(),
      tone: aiDiaryForm.tone,
      publishScenario: aiDiaryForm.publishScenario,
      imageCount: Number(aiDiaryForm.imageCount || 0)
    })
    ensureDraftCoverPrompt(generatedAiDraft.value)
    applyAiDraft()
    flash('AI 日记草稿已生成')
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, 'AI 日记生成失败'))
  } finally {
    aiDiaryGenerating.value = false
  }
}

function applyAiDraft() {
  if (!generatedAiDraft.value) return
  const draft = generatedAiDraft.value
  ensureDraftCoverPrompt(draft)
  if (!draft.coverImageUrl) {
    draft.coverImageUrl = textCoverUrl(draft)
  }
  diaryForm.title = draft.title || diaryForm.title
  diaryForm.content = buildDraftContent(draft) || draft.content || diaryForm.content
  diaryForm.interestsText = (draft.tags || []).join(', ')
  diaryForm.media = draftImages(draft)
  diaryForm.mediaText = mediaTextFromList(diaryForm.media)
}

function ensureDraftCoverPrompt(draft) {
  if (!draft) return
  if (!draft.coverImagePrompt) {
    const summary = draft.summary || draft.title || aiDiaryForm.topic
    draft.coverImagePrompt = `纯文字旅行日记封面，主文字为“${summary}”，清爽排版，留白充足，适合作为文章首图`
  }
}

function buildDraftContent(draft) {
  const lines = []
  if (draft.summary) lines.push(draft.summary)
  for (const paragraph of draft.paragraphs || []) {
    if (paragraph.heading) lines.push(paragraph.heading)
    if (paragraph.text) lines.push(paragraph.text)
  }
  return lines.join('\n\n')
}

function draftImages(draft) {
  return [draft.coverImageUrl, ...(draft.paragraphs || []).map((item) => item.imageUrl)].filter(Boolean)
}

function parseMediaText(text) {
  return String(text || '')
    .split(/\n|,|，/)
    .map((item) => item.trim())
    .filter(Boolean)
}

function mediaTextFromList(media) {
  return (media || []).join('\n')
}

function textCoverUrl(draft) {
  const title = draft.summary || draft.title || aiDiaryForm.topic || '旅行日记'
  const subtitle = draft.title && draft.title !== title ? draft.title : 'AI Travel Diary'
  const svg = `
    <svg xmlns="http://www.w3.org/2000/svg" width="1200" height="900" viewBox="0 0 1200 900">
      <rect width="1200" height="900" fill="#f3f7f1"/>
      <rect x="78" y="76" width="1044" height="748" rx="34" fill="#ffffff" stroke="#d6e1d7" stroke-width="6"/>
      <text x="600" y="392" text-anchor="middle" font-family="Microsoft YaHei, PingFang SC, Arial" font-size="78" font-weight="800" fill="#20322d">${escapeSvgText(title).slice(0, 34)}</text>
      <text x="600" y="492" text-anchor="middle" font-family="Inter, Arial" font-size="34" font-weight="700" fill="#246f5b">${escapeSvgText(subtitle).slice(0, 42)}</text>
      <text x="600" y="660" text-anchor="middle" font-family="Inter, Arial" font-size="28" fill="#6b7c73">TRAVEL NOTE</text>
    </svg>
  `
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`
}

function escapeSvgText(text) {
  return String(text || '').replace(/[&<>"']/g, (char) => {
    const entities = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&apos;' }
    return entities[char]
  })
}

function firstDraftImage(draft) {
  return draft?.coverImageUrl || draft?.paragraphs?.find((item) => item.imageUrl)?.imageUrl || ''
}

async function regenerateDraftImage(type, index = 0) {
  if (!generatedAiDraft.value) return
  const draft = generatedAiDraft.value
  const target = type === 'cover' ? draft : draft.paragraphs?.[index]
  const prompt = type === 'cover' ? draft.coverImagePrompt : target?.imagePrompt
  if (!prompt?.trim()) {
    flash('请先填写图片提示词')
    return
  }

  const key = type === 'cover' ? 'cover' : `paragraph-${index}`
  imageRegenerating.value = key
  try {
    const imageDraft = await api.generateAiDiary({
      topic: prompt.trim(),
      targetAudience: aiDiaryForm.targetAudience.trim() || '旅行日记读者',
      tone: '图片生成提示词',
      publishScenario: '日记配图',
      imageCount: 1
    })
    const nextImage = firstDraftImage(imageDraft)
    if (!nextImage) {
      flash('没有拿到新的图片，请调整提示词后再试')
      return
    }
    if (type === 'cover') {
      draft.coverImageUrl = nextImage
    } else if (target) {
      target.imageUrl = nextImage
    }
    applyAiDraft()
    flash(type === 'cover' ? '封面图已更新' : '段落配图已更新')
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '图片重新生成失败'))
  } finally {
    imageRegenerating.value = ''
  }
}

function resetDiaryFeed() {
  diaryQuery.value = ''
  diaryExactTitle.value = ''
  diaryDestinationQuery.value = ''
  diaryInterest.value = ''
  diaryOrderBy.value = 'popularity'
  diarySearchMode.value = 'recommend'
  selectedDiaryRegion.value = ''
  loadDiaryRecommendations()
}

async function openDiaryDetail(diary) {
  selectedDiary.value = await api.viewDiary(diary.id)
  selectedDiaryCompression.value = await api.diaryCompression(diary.id)
  await loadDiaryList()
}

async function rateDiary(score) {
  if (!selectedDiary.value) return
  try {
    selectedDiary.value = await api.rateDiary(selectedDiary.value.id, score)
    await loadDiaryList()
    flash(`已为日记评分 ${score} 分`)
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '日记评分失败'))
  }
}

async function openDiaryDestination(diary) {
  selectedDiary.value = null
  currentSection.value = 'travel'
  await searchDiaryLinkedPlaces(diary)
}

async function submitDiary() {
  if (!currentUser.value) {
    flash('请先登录后再发布日记')
    currentSection.value = 'users'
    return
  }
  const destinationText = [diaryForm.city, diaryForm.destination]
    .map((item) => item.trim())
    .filter(Boolean)
    .filter((item, index, values) => index === 0 || !item.includes(values[0]))
    .join(' ')
  const payload = {
    title: diaryForm.title,
    destination: destinationText || diaryForm.destination,
    author: currentUser.value.displayName,
    content: diaryForm.content,
    media: parseMediaText(diaryForm.mediaText).length ? parseMediaText(diaryForm.mediaText) : diaryForm.media || [],
    interests: interestsFromText(diaryForm.interestsText)
  }
  try {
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
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '日记保存失败'))
  }
}

function editDiary(diary) {
  if (!currentUser.value || diary.author !== currentUser.value.displayName) {
    flash('只能编辑自己的日记')
    return
  }
  diaryForm.id = diary.id
  diaryForm.title = diary.title
  diaryForm.city = guessDiaryCity(diary)
  diaryForm.destination = diary.destination
  diaryForm.content = diary.content
  diaryForm.interestsText = (diary.interests || []).join(', ')
  diaryForm.media = diary.media || []
  diaryForm.mediaText = mediaTextFromList(diaryForm.media)
  diaryView.value = 'create'
}

function resetDiaryForm() {
  diaryForm.id = ''
  diaryForm.title = ''
  diaryForm.city = ''
  diaryForm.destination = ''
  diaryForm.content = ''
  diaryForm.interestsText = ''
  diaryForm.mediaText = ''
  diaryForm.media = []
  generatedAiDraft.value = null
}

function openDiaryComposer() {
  if (!currentUser.value) {
    currentSection.value = 'users'
    flash('请先登录后再发布日记')
    return
  }
  if (!diaryForm.id) {
    resetDiaryForm()
  }
  diaryForm.city = diaryForm.city || city.value
  diaryView.value = 'create'
}

async function removeDiary(diaryOrId) {
  const diary = typeof diaryOrId === 'string' ? diaryList.value.find((item) => item.id === diaryOrId) : diaryOrId
  if (!diary) return
  if (!currentUser.value || diary.author !== currentUser.value.displayName) {
    flash('只能删除自己的日记')
    return
  }
  try {
    await api.deleteDiary(diary.id)
    flash('日记已删除')
    await loadDiaryList()
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '日记删除失败'))
  }
}

async function login() {
  if (!loginForm.username.trim() || !loginForm.password.trim()) {
    flash('请输入用户名和密码')
    return
  }
  authLoading.value = true
  try {
    currentUser.value = await api.login({
      username: loginForm.username.trim(),
      password: loginForm.password
    })
    persistUser(currentUser.value)
    syncCurrentUserForms()
    resetDiaryForm()
    resetAuthForms()
    flash(`欢迎回来，${currentUser.value.displayName}`)
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '登录失败'))
  } finally {
    authLoading.value = false
  }
}

async function register() {
  if (!registerForm.username.trim() || !registerForm.password.trim() || !registerForm.displayName.trim()) {
    flash('注册需要填写用户名、密码和昵称')
    return
  }
  if (registerForm.username.trim().length < 3) {
    flash('用户名至少需要 3 个字符')
    return
  }
  if (registerForm.password.length < 6) {
    flash('密码至少需要 6 位')
    return
  }
  if (registerForm.password !== registerForm.confirmPassword) {
    flash('两次输入的密码不一致')
    return
  }
  if (registerForm.email.trim() && !isValidEmail(registerForm.email.trim())) {
    flash('邮箱格式不正确')
    return
  }
  authLoading.value = true
  try {
    currentUser.value = await api.register({
      username: registerForm.username.trim(),
      password: registerForm.password,
      displayName: registerForm.displayName.trim(),
      email: registerForm.email.trim(),
      interests: interestsFromText(registerForm.interestsText),
      bio: '新注册用户'
    })
    persistUser(currentUser.value)
    syncCurrentUserForms()
    resetDiaryForm()
    resetAuthForms()
    flash(`注册成功，当前用户：${currentUser.value.displayName}`)
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '注册失败'))
  } finally {
    authLoading.value = false
  }
}

async function saveProfile() {
  if (!currentUser.value) return
  const oldDisplayName = currentUser.value.displayName
  if (!profileForm.displayName.trim()) {
    flash('昵称不能为空')
    return
  }
  if (profileForm.email.trim() && !isValidEmail(profileForm.email.trim())) {
    flash('邮箱格式不正确')
    return
  }
  try {
    currentUser.value = await api.updateUser(currentUser.value.id, {
      displayName: profileForm.displayName.trim(),
      email: profileForm.email.trim(),
      interests: interestsFromText(profileForm.interestsText),
      bio: profileForm.bio.trim()
    })
    if (oldDisplayName && oldDisplayName !== currentUser.value.displayName) {
      previousDisplayNames.value = [...new Set([...previousDisplayNames.value, oldDisplayName])]
      persistDisplayNames(previousDisplayNames.value)
    }
    persistUser(currentUser.value)
    syncCurrentUserForms()
    flash('个人资料已保存')
  } catch (error) {
    console.error(error)
    flash(apiErrorMessage(error, '个人资料保存失败'))
  }
}

function isValidEmail(email) {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)
}

function resetAuthForms() {
  loginForm.username = ''
  loginForm.password = ''
  registerForm.username = ''
  registerForm.password = ''
  registerForm.confirmPassword = ''
  registerForm.displayName = ''
  registerForm.email = ''
  registerForm.interestsText = ''
}

function logout() {
  currentUser.value = null
  previousDisplayNames.value = []
  persistUser(null)
  persistDisplayNames([])
  syncCurrentUserForms()
  resetDiaryForm()
  flash('已退出登录')
}

onMounted(() => {
  bootstrap().catch((error) => {
    console.error(error)
    flash(apiErrorMessage(error, '初始化失败，请检查后端是否已启动'))
  })
})
</script>
