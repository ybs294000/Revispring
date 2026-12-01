import tempfile,unittest
from pathlib import Path
from scripts.verify_native_repair import read_report,combine

class NativeRepairGateTest(unittest.TestCase):
    def test_repaired_case_and_unchanged_passes_are_all_required(self):
        full={('ExamTest','author'):'failure',('StorageTest','restore'):'passed',('QuizTest','grade'):'passed'}
        accepted=combine(full,[{('ExamTest','author'):'passed'}],3,{'ExamTest'})
        self.assertEqual(3,len(accepted));self.assertEqual('rerun',accepted[('ExamTest','author')]);self.assertEqual('full',accepted[('StorageTest','restore')])
        for repairs,expected,allowed in [([],3,{'ExamTest'}),([{('QuizTest','grade'):'passed'}],3,{'ExamTest'}),([{('ExamTest','author'):'failure'}],3,{'ExamTest'}),([{('ExamTest','other'):'passed'}],3,{'ExamTest'}),([{('ExamTest','author'):'passed'}],4,{'ExamTest'}),([{('ExamTest','author'):'passed'}],3,{'QuizTest'}),([{('ExamTest','author'):'passed'},{('ExamTest','author'):'passed'}],3,{'ExamTest'})]:
            with self.subTest(repairs=repairs,expected=expected,allowed=allowed),self.assertRaises(AssertionError):combine(full,repairs,expected,allowed)
    def test_every_failed_class_requires_its_own_passing_case(self):
        full={('ExamTest','author'):'failure',('AudioTest','record'):'failure',('QuizTest','grade'):'passed'}
        first={('ExamTest','author'):'passed'};second={('AudioTest','record'):'passed'}
        with self.assertRaises(AssertionError):combine(full,[first],3,{'ExamTest','AudioTest'})
        self.assertEqual(3,len(combine(full,[first,second],3,{'ExamTest','AudioTest'})))
    def test_xml_rejects_wrong_devices_duplicates_hidden_errors_and_missing_cases(self):
        valid='<testsuites tests="1" failures="0" errors="0" skipped="0"><testsuite><properties><property name="device" value="emulator-5556"/></properties><testcase classname="ExamTest" name="author"/></testsuite></testsuites>'
        with tempfile.TemporaryDirectory() as folder:
            path=Path(folder)/'report.xml';path.write_text(valid);self.assertEqual({('ExamTest','author'):'passed'},read_report(path,'emulator-5556'))
            variants=[valid.replace('emulator-5556','emulator-5554'),valid.replace('tests="1"','tests="2"'),valid.replace('<testcase classname="ExamTest" name="author"/>','<testcase classname="ExamTest" name="author"/><testcase classname="ExamTest" name="author"/>'),valid.replace('<testcase classname="ExamTest" name="author"/>','<testcase classname="ExamTest" name="author"><error/></testcase>'),valid.replace('<testcase classname="ExamTest" name="author"/>','')]
            for text in variants:
                path.write_text(text)
                with self.subTest(text=text),self.assertRaises(AssertionError):read_report(path,'emulator-5556')

if __name__=='__main__':unittest.main()
