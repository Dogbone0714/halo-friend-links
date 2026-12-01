import { definePlugin } from '@halo-dev/console-shared'
import { IconLink } from '@halo-dev/components'
import { markRaw } from 'vue'
import FriendLinksView from './views/FriendLinksView.vue'

export default definePlugin({
  components: {},
  routes: [
    {
      parentName: 'Root',
      route: {
        path: '/friend-links-universe',
        name: 'FriendLinksUniverse',
        component: FriendLinksView,
        meta: {
          title: '友站宇宙',
          searchable: true,
          permissions: ['plugin:friend-links-universe:view'],
          menu: {
            name: '友站宇宙',
            group: 'content',
            icon: markRaw(IconLink),
            priority: 40,
          },
        },
      },
    },
  ],
  extensionPoints: {},
})
