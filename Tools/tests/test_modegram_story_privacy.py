import unittest
from pathlib import Path
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
STORIES = ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/Stories/StoriesController.java'

class StoryPrivacyTests(unittest.TestCase):
    def test_both_story_view_paths_are_guarded_before_state_changes(self):
        text = STORIES.read_text()
        main = text[text.index('public boolean markStoryAsRead(TL_stories.PeerStories'):text.index('public int getMaxStoriesReadId')]
        guard = main.index('ModeGramSettings.isHideReadEnabled()')
        self.assertLess(guard, main.index('userStories.max_read_id = newReadId'))
        self.assertLess(guard, main.index('TL_stories.TL_stories_readStories'))
        self.assertIn('dialogId != getSelfUserId()', main)
        profile = text[text.index('protected boolean markAsRead(int storyId) {\n            // Profile/archive'):]
        guard = profile.index('ModeGramSettings.isHideReadEnabled()')
        self.assertLess(guard, profile.index('seenStories.add(storyId)'))
        self.assertLess(guard, profile.index('TL_stories.TL_stories_incrementStoryViews'))
        self.assertIn('getClientUserId()', profile[:guard])
        java = list((ROOT / 'TMessagesProj/src/main/java').rglob('*.java'))
        for request in ('new TL_stories.TL_stories_readStories()', 'new TL_stories.TL_stories_incrementStoryViews()'):
            self.assertEqual(sum(p.read_text().count(request) for p in java), 1)

    def test_setting_description_mentions_stories(self):
        for lang in ('values', 'values-ru', 'values-uk'):
            tree = ET.parse(ROOT / 'TMessagesProj/src/main/res' / lang / 'strings.xml')
            self.assertTrue(tree.find("string[@name='ModeGramHideReadInfo']").text)

if __name__ == '__main__':
    unittest.main()
