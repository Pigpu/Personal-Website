import { createRouter, createWebHistory } from 'vue-router'
// 导入你刚创建的视图组件
import HomeView from '../views/HomeView.vue'
import CareerView from '../views/CareerView.vue'
import EditorView from '../views/EditorView.vue'
import ArticlesView from '../views/ArticlesView.vue'
import ArticleDetailView from '../views/ArticleDetailView.vue'
import LoginView from '../views/LoginView.vue'
import ProjectListView from '../views/ProjectListView.vue' 
import ProjectUploadView from '../views/ProjectUploadView.vue'
import AboutView from '../views/AboutView.vue'
import PaperView from '../views/PaperView.vue'


const routes = [
  {
    path: '/',
    name: 'home',
    component: HomeView
  },
  {
    path: '/career',
    name: 'career',
    component: CareerView
  },
  {
    path: '/editor',
    name: 'editor',
    component: EditorView
  },
  {
    path: '/articles',
    name: 'articles',
    component: ArticlesView
  },
  {
    path: '/about',
    name: 'about',
    component: AboutView
  },
  {
    path: '/guestbook',
    name: 'guestbook',
    component: () => import('../views/GuestbookView.vue')
  },
  {
    path: '/article/:id',
    name: 'article-detail',
    component: ArticleDetailView
  },
  {
    path: '/login',
    name: 'login',
    component: LoginView
  },
  {
    path: '/profile',
    name: 'profile',
    component: () => import('../views/UserProfileView.vue')
  },
  {
    path: '/projects',
    name: 'Projects',
    component: ProjectListView
  },
  {
    path: '/paper',
    name: 'paper',
    component: PaperView
  },
  {
    path: '/projects/upload',
    name: 'ProjectUpload',
    component: ProjectUploadView
  },
  {
  path: '/projects/:id', 
  name: 'ProjectDetail',
  component: () => import('../views/ProjectDetailView.vue')
  },
  {
    path: '/premium-admin',
    name: 'PremiumAdmin',
    component: () => import('../views/PremiumAdminView.vue'),
    meta: {
      title: '私密音频管理',
      requiresAuth: true
    }
  },
  {
    path: '/exclusive-player/:uuid',
    name: 'ExclusivePlayer',
    component: () => import('../views/ExclusivePlayerView.vue'),
    meta: { title: '专属私享节目' }
  },
]

const router = createRouter({
  history: createWebHistory(), // 使用 HTML5 模式，URL 看起来很干净，没有 #
  routes,
  // 每次切换页面时，自动滚动到最顶部
  scrollBehavior() {
    return { top: 0 }
  }
})

export default router
