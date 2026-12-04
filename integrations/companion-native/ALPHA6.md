# Alpha 6 — SDK cache initialization

Build 279. Alpha 5 runtime trace confirmed two ignored DiskReadViolations at 23:41:59 and then a fatal DiskWriteViolation in File.mkdir / ContextImpl.getDir / DynamicApiFactory.getCarApiClassLoader / newCarActivityServiceProxy. Extend only the existing stack-scoped rule to DiskWriteViolation. All unrelated thread and VM policies remain intact; no changes to host restrictions or RC4. Build and DHU runtime verification required. Test parked only.
